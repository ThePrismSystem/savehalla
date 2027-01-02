package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SigilStateKey
import io.github.theprismsystem.savehalla.core.backup.UnfinishedRestore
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
                SafetyCopies(File(dir, "safety"), { now })
                    .open(disc.path, root.path, listOf(gci)) { path, into ->
                        File(path).copyTo(into)
                    }.folder
            }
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
