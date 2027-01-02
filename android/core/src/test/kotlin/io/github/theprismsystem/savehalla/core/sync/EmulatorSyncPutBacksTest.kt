package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.PutBackEnd
import io.github.theprismsystem.savehalla.core.backup.PutBackNews
import io.github.theprismsystem.savehalla.core.backup.SigilStateKey
import io.github.theprismsystem.savehalla.core.backup.UnfinishedRestore
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A run first puts back the copies a restore that stopped partway left waiting. */
class EmulatorSyncPutBacksTest : EmulatorSyncFixture() {
    /** A restore over the save that was cut off, with the copy from before it noted. Returns the copy. */
    private fun cutOffRestore(): File {
        write(gci, "before the restore")
        val kept =
            runBlocking {
                safetyIn(File(dir, "safety")) { now }
                    .open(disc.path, root.path, listOf(gci)) { path, into ->
                        File(path).copyTo(into)
                    }.folder
            }
        KeptCopy(kept).noteWrite("${root.path}/$gci", added = false)
        write(gci, "half written")
        records.update { it.copy(pendingPutBacks = mapOf(GameKey(pkg, disc.path) to kept.path)) }
        return kept
    }

    @Test
    fun pendingPutBackGoesBackBeforePlanning() {
        cutOffRestore()
        sync(twoWay = twoWay())
        assertEquals("before the restore", File(root, gci).readText())
        assertEquals(emptyMap(), records.read().pendingPutBacks)
    }

    @Test
    fun pendingPutBackGoesBackWhenRommsGamesCantBeRead() {
        cutOffRestore()
        catalogFailure = RommException.Unreachable(IOException("down"))
        assertFailsWith<RommException.Unreachable> { sync(twoWay = twoWay()) }
        assertEquals("before the restore", File(root, gci).readText())
    }

    @Test
    fun aSyncThatWritesNothingLeavesTheEmulatorsProcess() {
        sync(twoWay = twoWay())
        assertEquals(0, asked)
        cutOffRestore()
        sync(twoWay = twoWay())
        assertEquals(1, asked)
    }

    @Test
    fun gameWaitingForItsPutBackIsNotUploaded() {
        cutOffRestore()
        // Its emulator runs, so the copy can't go back under it yet.
        running = true
        assertEquals(SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList()), sync(twoWay = twoWay()))
        assertEquals("half written", File(root, gci).readText())
        assertEquals(emptyList(), saves)
        running = false
        val result = assertIs<SyncResult.Ran>(sync(twoWay = twoWay()))
        assertEquals(BackupOutcome.Done(1, 0), result.outcome)
        // Nothing says what the restore left, so the player hears where their save is if they played on.
        assertTrue("under Older saves" in result.fallback.orEmpty(), result.fallback)
    }

    /** The save is back, so no later run puts it back and tells of it by itself. */
    @Test
    fun aRunThatStopsLeavesItToTheNextToTell() {
        cutOffRestore()
        catalogFailure = RommException.Unreachable(IOException("down"))
        assertFailsWith<RommException.Unreachable> { sync(twoWay = twoWay()) }
        assertEquals(mapOf(GameKey(pkg, disc.path) to PutBackNews(PutBackEnd.REPLACED)), records.read().putBackNews)
        stores.forgetServer(catalogStore)
        catalogFailure = null
        uploadFailure = RommException.Unreachable(IOException("down"))
        val retried = assertIs<SyncResult.Ran>(sync(twoWay = twoWay()))
        assertIs<BackupOutcome.Retry>(retried.outcome)
        assertNull(retried.fallback)
        uploadFailure = null
        assertTrue("under Older saves" in assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).fallback.orEmpty())
        assertNull(assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).fallback)
    }

    @Test
    fun whatBecameOfACopyIsToldOnceByTheRunThatFinishes() {
        val texts =
            mapOf(
                PutBackEnd.LOST to "is gone",
                PutBackEnd.REPLACED to "on Card A went back too",
                PutBackEnd.MIXED to "didn't put it back",
                PutBackEnd.ON_DRIVE to "Xbox drive",
                PutBackEnd.PLAYED_ON to "a mix of two saves",
            )
        texts.forEach { (end, text) ->
            val cards = if (end == PutBackEnd.REPLACED) setOf("Card A") else emptySet()
            val other = GameKey("other", disc.path) to PutBackNews(PutBackEnd.LOST)
            val news = mapOf(GameKey(pkg, disc.path) to PutBackNews(end, cards), other)
            records.update { it.copy(putBackNews = news) }
            write(gci, "played on before $end")
            uploadFailure = RommException.Unreachable(IOException("down"))
            assertIs<BackupOutcome.Retry>(assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).outcome)
            uploadFailure = null
            assertTrue(text in assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).fallback.orEmpty(), text)
            assertNull(assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).fallback)
            assertEquals(mapOf(other), records.read().putBackNews)
        }
    }

    /** The sync that follows would take the note away again within seconds. */
    @Test
    fun theSyncThatFollowsTellsOfACopyThatIsGone() {
        cutOffRestore().deleteRecursively()
        assertNull(runBlocking { WaitingPutBacks(stores, listOf(dolphin)).putBack(pkg, access, twoWay(), true) })
        assertTrue("is gone" in assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).fallback.orEmpty())
    }

    /** No sync takes the note away for an emulator that is signed out. */
    @Test
    fun theNoteThatASaveWaitsGoesOnceItIsBack() {
        val kept = cutOffRestore()
        val left =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ): Unit = throw IOException("no space")
            }
        val note = runBlocking { WaitingPutBacks(stores, listOf(dolphin)).putBack(pkg, left, twoWay()) }
        assertTrue("can't put back" in note.orEmpty(), note)
        val stopped = EmulatorError("RomM refused the sign-in.", 1)
        records.update {
            it.copy(emulatorErrors = mapOf(pkg to EmulatorError(note.orEmpty(), 1, ran = true), "other" to stopped))
        }
        File(kept, "unsure").delete()
        assertNull(putBack())
        assertEquals("before the restore", File(root, gci).readText())
        assertEquals(mapOf("other" to stopped), records.read().emulatorErrors)
    }

    /** Else each close would notify twice, as the sync has more to tell. */
    @Test
    fun onlyTheSyncThatFollowsTellsThatASaveWaits() {
        cutOffRestore()
        val stuck =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ): Unit = throw IOException("no space")
            }
        assertNull(runBlocking { WaitingPutBacks(stores, listOf(dolphin)).putBack(pkg, stuck, twoWay(), true) })
        val folder = File(root, gci).parentFile
        folder.setWritable(false)
        val ran = sync(twoWay = twoWay())
        folder.setWritable(true)
        assertTrue("can't put back" in assertIs<SyncResult.Ran>(ran).fallback.orEmpty())
    }

    @Test
    fun aNoteOfSomethingElseStaysAfterAPutBack() {
        cutOffRestore()
        val note = EmulatorError("SaveHalla can't read the memory card b.raw.", 1, ran = true)
        records.update { it.copy(emulatorErrors = mapOf(pkg to note)) }
        putBack()
        assertEquals(mapOf(pkg to note), records.read().emulatorErrors)
    }

    /** Alone, it would look like the only one of the two with a save. */
    @Test
    fun anotherFileOfAGameThatWaitsIsNotSyncedInItsPlace() {
        val hack = File(games, "SaveHalla Disc (Hack) (USA).iso").apply { writeText("hack") }
        identities[hack.name] = GameIdentity("gamecube", "4748414b", "GHAK", "GHAK", 0)
        roms = mutableListOf(rom(7, null).copy(name = "SaveHalla Disc"))
        write("GC/USA/Card A/01-GHAK-SaveHalla.gci", "the hack's")
        cutOffRestore()
        running = true
        assertEquals(SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList()), sync(twoWay = twoWay()))
        assertEquals(emptyList(), saves)
        running = false
        val result = assertIs<SyncResult.Ran>(sync(twoWay = twoWay()))
        assertEquals(setOf(disc.path, hack.path), result.needsAnswer.toSet())
        assertEquals(emptyList(), saves)
    }

    private fun putBack(definitions: List<EmulatorDefinition> = listOf(dolphin)) =
        runBlocking { WaitingPutBacks(stores, definitions).putBack(pkg, access, twoWay()) }

    @Test
    fun aSaveGoesBackWithTheEmulatorOffAndSignedOut() {
        cutOffRestore()
        settings.update { it.copy(watched = emptySet(), signedOut = true) }
        catalogFailure = RommException.Unreachable(IOException("down"))
        assertTrue("under Older saves" in putBack().orEmpty())
        assertEquals("before the restore", File(root, gci).readText())
        assertEquals(0, platformCalls + listings)
        // Once the emulator is on again, its first sync tells of it too, as nothing showed it meanwhile.
        settings.update { it.copy(watched = setOf(pkg), signedOut = false) }
        catalogFailure = null
        assertTrue("under Older saves" in assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).fallback.orEmpty())
    }

    @Test
    fun theSyncThatFollowsTellsOfTheSave() {
        cutOffRestore()
        assertNull(runBlocking { WaitingPutBacks(stores, listOf(dolphin)).putBack(pkg, access, twoWay(), true) })
        assertEquals("before the restore", File(root, gci).readText())
        assertTrue("under Older saves" in assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).fallback.orEmpty())
    }

    @Test
    fun aSaveWaitsWhileItsEmulatorRunsOrIsGone() {
        assertNull(putBack())
        cutOffRestore()
        running = true
        assertNull(putBack())
        running = false
        assertNull(putBack(emptyList()))
        assertNull(putBack(listOf(dolphin.copy(saveRoot = listOf("${dir.path}/none")))))
        assertEquals("half written", File(root, gci).readText())
        assertEquals(1, records.read().pendingPutBacks.size)
    }

    @Test
    fun aCopyThatIsGoneIsToldByItself() {
        cutOffRestore().deleteRecursively()
        assertTrue("is gone" in putBack().orEmpty())
        assertEquals(emptyMap(), records.read().pendingPutBacks)
    }

    @Test
    fun putBackSurvivesAChangeOfServer() {
        cutOffRestore()
        stores.forgetServer(JsonFileStore(File(dir, "catalog.json"), CatalogCache.serializer()) { CatalogCache() })
        sync(twoWay = twoWay())
        assertEquals("before the restore", File(root, gci).readText())
    }

    /** Else the half-written save would go to the new server as the player's when its backup is lost too. */
    @Test
    fun whatSigilSaidOfAStoppedRestoreSurvivesAChangeOfServer() {
        cutOffRestore()
        val unfinished = UnfinishedRestore(SigilStateKey(pkg, "gamecube", "dolphin_standalone"), "bWl4")
        records.update { it.copy(unfinished = mapOf(GameKey(pkg, disc.path) to unfinished)) }
        stores.forgetServer(JsonFileStore(File(dir, "catalog.json"), CatalogCache.serializer()) { CatalogCache() })
        assertEquals(unfinished, records.read().unfinished[GameKey(pkg, disc.path)])
    }

    @Test
    fun gameWhoseCopyIsGoneSyncsAgainAndSaysSo() {
        cutOffRestore().deleteRecursively()
        val result = assertIs<SyncResult.Ran>(sync(twoWay = twoWay()))
        assertEquals(BackupOutcome.Done(1, 0), result.outcome)
        assertTrue("SaveHalla Disc (USA)" in result.fallback.orEmpty(), result.fallback)
        assertNull(assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).fallback)
    }

    @Test
    fun glanceLeavesOutAGameThatWaitsForItsPutBack() {
        write(gci)
        sync()
        val path =
            stores.records
                .read()
                .games.keys
                .single()
        stores.records.update { it.copy(pendingPutBacks = mapOf(path to "/safety/1")) }
        assertEquals(emptyList(), runBlocking { glanceSync().glance(pkg, access).seen }.flatMap { it.targets })
    }
}
