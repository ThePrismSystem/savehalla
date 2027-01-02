package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SigilStateKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.UnfinishedRestore
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PutBacksTest {
    private val dir: File = Files.createTempDirectory("putbacks").toFile()
    private val root = File(dir, "saves").apply { mkdirs() }
    private val safety = safetyIn(File(dir, "safety")) { 1L }
    private val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    private val putBacks = PutBacks(safety, records)
    private val access = LocalRootAccess()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    /** A copy of [paths] waiting to go back, as a restore that [wrote] them leaves it. */
    private fun waiting(
        vararg paths: String,
        wrote: Boolean = true,
    ): File {
        val kept =
            runBlocking {
                safety.open(GAME, root.path, paths.toList()) { path, into -> File(path).copyTo(into) }.folder
            }
        if (wrote) paths.forEach { KeptCopy(kept).noteWrite("${root.path}/$it", added = false) }
        records.write(
            SyncRecords(
                games = mapOf(KEY to GameRecord(1, pkg = PKG, errors = GameErrors(pull = "stopped"))),
                pendingPutBacks = mapOf(KEY to kept.path),
            ),
        )
        return kept
    }

    private fun pending(over: SaveRootAccess = access) = runBlocking { putBacks.pending(PKG, over) }

    private fun stillWaiting() = KEY in records.read().pendingPutBacks

    @Test
    fun fileTheRestoreRemovedComesBack() {
        File(root, "a.sav").writeText("old a")
        File(root, "b.sav").writeText("old b")
        val kept = waiting("a.sav", "b.sav")
        // The restore rewrote one file and removed the other, then stopped.
        File(root, "a.sav").writeText("half")
        File(root, "b.sav").delete()
        runBlocking { putBacks.noteLeft(KeptCopy(kept), access) }
        assertEquals(PutBacks.Done(), pending())
        assertEquals("old a", File(root, "a.sav").readText())
        assertEquals("old b", File(root, "b.sav").readText())
        assertFalse(stillWaiting())
        assertNull(
            records
                .read()
                .games
                .getValue(KEY)
                .problem,
        )
    }

    @Test
    fun fileTheRestoreAddedIsRemoved() {
        File(root, "a.sav").writeText("old a")
        val kept = waiting("a.sav")
        KeptCopy(kept).noteWrite("${root.path}/a.sav", added = false)
        File(root, "a.sav").writeText("new a")
        KeptCopy(kept).noteWrite("${root.path}/c.sav", added = true)
        File(root, "c.sav").writeText("new c")
        // Noted, but the device went down before it was written.
        KeptCopy(kept).noteWrite("${root.path}/d.sav", added = true)
        File(kept, "writes.txt").appendText("+\"${root.path}/cut o")
        pending()
        assertEquals("old a", File(root, "a.sav").readText())
        assertEquals(listOf("a.sav"), root.list().orEmpty().toList())
    }

    @Test
    fun aRestoreThatStoppedBeforeItsFirstWritePutsNothingBack() {
        File(root, "a.sav").writeText("old a")
        waiting("a.sav", wrote = false)
        File(root, "a.sav").writeText("two hours of play")
        assertEquals(PutBacks.Done(), pending())
        assertEquals("two hours of play", File(root, "a.sav").readText())
        assertFalse(stillWaiting())
    }

    /** The first versions noted no writes, and their copies have no hashes. */
    @Test
    fun aCopyOfTheFirstVersionsStillGoesBack() {
        File(root, "a.sav").writeText("old a")
        val manifest = File(waiting("a.sav", wrote = false), "manifest.json")
        manifest.writeText("""{"game":"$GAME","root":"${root.path}","paths":["a.sav"]}""")
        File(root, "a.sav").writeText("half")
        assertEquals(listOf(GAME), pending().replaced)
        assertEquals("old a", File(root, "a.sav").readText())
    }

    /** An earlier version took a folder of many games for one save. The other games were played since. */
    @Test
    fun aCopyWithSavesOfOtherGamesDoesNotGoBack() {
        val other = "saves/0400486024DEC000/010074F013262000/save.dat"
        File(root, other).apply { parentFile.mkdirs() }.writeText("old")
        waiting(other)
        File(root, other).writeText("played since")
        val done = pending()
        assertEquals(listOf(GAME), done.mixed)
        assertTrue("other games" in assertNotNull(done.note()))
        assertEquals("played since", File(root, other).readText())
        assertFalse(stillWaiting())
        // The files are half of each save, so they must not go up as the player's.
        assertNotNull(
            records
                .read()
                .games
                .getValue(KEY)
                .problem,
        )
    }

    @Test
    fun aSaveOfAnotherGameTheRestoreAddedIsNotRemoved() {
        val own = "saves/0400486024DEC000/save.dat"
        val other = File(root, "saves/0400486024DEC000/010074F013262000/save.dat")
        File(root, own).apply { parentFile.mkdirs() }.writeText("old")
        val kept = waiting(own)
        KeptCopy(kept).noteWrite(other.path, added = true)
        other.apply { parentFile.mkdirs() }.writeText("played since")
        assertEquals(listOf(GAME), pending().mixed)
        assertEquals("played since", other.readText())
    }

    @Test
    fun withoutANoteWhatIsReplacedIsKeptOnce() {
        File(root, "a.sav").writeText("old a")
        val kept = waiting("a.sav")
        // The app was killed, so nothing says whether this is the restore's or the player's.
        File(root, "a.sav").writeText("could be the player's")
        val full =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ): Unit = throw IOException("no space")
            }
        repeat(2) { pending(full) }
        assertTrue(stillWaiting())
        pending()
        assertEquals("old a", File(root, "a.sav").readText())
        val other = assertNotNull(safety.of(GAME).singleOrNull { it.folder != kept })
        assertEquals("could be the player's", File(other.folder, "a.sav").readText())
    }

    @Test
    fun putBackWaitsWhileTheSaveCantBeRead() {
        File(root, "a.sav").writeText("old a")
        waiting("a.sav")
        val unreadable =
            object : SaveRootAccess by access {
                override suspend fun copy(
                    path: String,
                    into: File,
                ): Unit = throw IOException("unreadable")
            }
        File(root, "a.sav").writeText("half")
        val done = pending(unreadable)
        assertEquals(PutBacks.Done(waiting = mapOf(GAME to "unreadable")), done)
        assertTrue("(unreadable)" in done.note().orEmpty(), done.note())
        assertTrue(stillWaiting())
        assertEquals("half", File(root, "a.sav").readText())
    }

    /** Access that can't write [name], as when the storage is full or the helper goes away. */
    private fun failingOn(
        name: String,
        why: String? = "no space",
    ) = object : SaveRootAccess by access {
        override suspend fun write(
            path: String,
            from: File,
        ) {
            if (path.endsWith(name)) throw IOException(why)
            access.write(path, from)
        }
    }

    /** A restore that wrote a.sav, b.sav and the new c.sav, and was then cut off with the app. */
    private fun cutOff(): File {
        File(root, "a.sav").writeText("old a")
        File(root, "b.sav").writeText("old b")
        val kept = waiting("a.sav", "b.sav")
        KeptCopy(kept).noteWrite("${root.path}/c.sav", added = true)
        listOf("a", "b", "c").forEach { File(root, "$it.sav").writeText("new $it") }
        return kept
    }

    private fun saves() = listOf("a", "b", "c").map { File(root, "$it.sav").takeIf(File::exists)?.readText() }

    private val before = listOf("old a", "old b", null)

    @Test
    fun aPutBackThatStopsHalfwayGoesOnAtTheNextRun() {
        cutOff()
        assertEquals(mapOf(GAME to "no space"), pending(failingOn("b.sav")).waiting)
        assertEquals(listOf("old a", "new b", "new c"), saves())
        assertTrue(stillWaiting())
        assertEquals(listOf(GAME), pending().replaced)
        assertEquals(before, saves())
        assertFalse(stillWaiting())
    }

    /** The manifests of the first versions don't say what each file held. */
    @Test
    fun soDoesThatOfACopyFromBeforeSeals() {
        val kept = cutOff()
        File(kept, "manifest.json").writeText("""{"game":"$GAME","root":"${root.path}","paths":["a.sav","b.sav"]}""")
        pending(failingOn("b.sav"))
        pending()
        assertEquals(before, saves())
    }

    @Test
    fun aPutBackThatCannotRemoveWhatTheRestoreAddedGoesOnToo() {
        cutOff()
        val stuck =
            object : SaveRootAccess by access {
                override suspend fun remove(path: String): Unit = throw IOException("busy")
            }
        assertEquals(mapOf(GAME to "busy"), pending(stuck).waiting)
        assertEquals(listOf("old a", "old b", "new c"), saves())
        pending()
        assertEquals(before, saves())
    }

    /** All files are back, but the app was killed before the records said so. */
    @Test
    fun aPutBackCutOffAtItsEndIsDoneAgain() {
        cutOff()
        pending(failingOn("b.sav"))
        File(root, "b.sav").writeText("old b")
        File(root, "c.sav").delete()
        pending()
        assertEquals(before, saves())
        assertFalse(stillWaiting())
    }

    @Test
    fun aSaveMadeAfterAPutBackStoppedHalfwayStays() {
        cutOff()
        pending(failingOn("b.sav"))
        File(root, "a.sav").writeText("played on")
        val done = pending()
        assertEquals(PutBacks.Done(playedOn = listOf(GAME)), done)
        assertTrue("a mix of two saves" in done.note().orEmpty(), done.note())
        assertEquals(listOf("played on", "new b", "new c"), saves())
        assertFalse(stillWaiting())
    }

    /** The player is told to find the copy, so the time that it waited doesn't count. */
    @Test
    fun theCopyOfAMixedSaveIsKeptAMonthFromThen() {
        var up = 0L
        val notes = JsonFileStore(File(dir, "ages.json"), AgeNotes.serializer()) { AgeNotes() }
        val aging = SafetyCopies(File(dir, "safety"), { SafetyCopies.EARLIEST + up }, CopyAges(notes) { Uptime(1, up) })
        val kept = cutOff()
        pending(failingOn("b.sav"))
        aging.prune(setOf(kept.path))
        up += SafetyCopies.KEEP_MS
        File(root, "a.sav").writeText("played on")
        assertEquals(listOf(GAME), runBlocking { PutBacks(aging, records).pending(PKG, access) }.playedOn)
        aging.prune()
        up += SafetyCopies.KEEP_MS - 1
        aging.prune()
        assertEquals(1, aging.of(GAME).size)
        up += 1
        aging.prune()
        assertEquals(emptyList(), aging.of(GAME))
    }

    @Test
    fun aSaveMadeWholeAfterAPutBackStoppedIsNoMix() {
        cutOff()
        pending(failingOn("b.sav"))
        listOf("b", "c").forEach { File(root, "$it.sav").writeText("played on") }
        val kept = records.read()
        // The put-back got as far as a.sav, which is older than the rest.
        assertEquals(PutBacks.Done(playedOn = listOf(GAME)), pending())
        records.write(kept)
        File(root, "a.sav").writeText("played on")
        assertEquals(PutBacks.Done(), pending())
        assertEquals(List(3) { "played on" }, saves())
    }

    /** The other games of the emulator still sync. */
    @Test
    fun aFileThatCannotBeReadMakesThePutBackWait() {
        cutOff()
        pending(failingOn("a.sav"))
        val unreadable =
            object : SaveRootAccess by access {
                override suspend fun sha256(path: String): String = throw IOException("unreadable")
            }
        assertEquals(mapOf(GAME to "unreadable"), pending(unreadable).waiting)
        assertTrue(stillWaiting())
        pending()
        assertEquals(before, saves())
    }

    /** Another game played since is on the same card, so it goes back too. */
    @Test
    fun theOtherGamesOfACardThatWentBackAreToldOf() {
        File(root, "card.ps2").writeText("old")
        waiting("card.ps2")
        File(root, "card.ps2").writeText("another game played")
        records.update {
            val entry = FileEntry("card.ps2", false, 3, 1)
            val other = GameRecord(2, mapOf("card.ps2" to entry), pkg = PKG)
            it.copy(games = it.games + (GameKey(PKG, "/g/b.gba") to other))
        }
        val done = pending()
        assertEquals(setOf("card.ps2"), done.cards)
        assertTrue("other games on card.ps2 went back too" in done.note().orEmpty(), done.note())
    }

    @Test
    fun aSaveThePlayerDeletedSinceDoesNotComeBack() {
        cutOff()
        pending(failingOn("a.sav"))
        File(root, "a.sav").delete()
        assertEquals(PutBacks.Done(playedOn = listOf(GAME)), pending())
        assertEquals(listOf(null, "new b", "new c"), saves())
    }

    @Test
    fun aPutBackThatKeepsFailingIsToldAtEachRun() {
        cutOff()
        repeat(3) {
            val note = pending(failingOn("a.sav", null)).note().orEmpty()
            assertTrue("of a stopped partway" in note && "(IOException)" in note, note)
            assertEquals(PullRunner.INCOMPLETE, errorOfGame())
        }
        pending()
        assertNull(errorOfGame())
        assertEquals(before, saves())
    }

    /** A first restore can be cut off before the game has a record. */
    @Test
    fun aGameWithoutARecordIsToldOfToo() {
        cutOff()
        records.update { it.copy(games = emptyMap()) }
        assertEquals(mapOf(GAME to "no space"), pending(failingOn("a.sav")).waiting)
        assertEquals(emptyMap(), records.read().games)
        assertTrue(stillWaiting())
    }

    private fun errorOfGame() =
        records
            .read()
            .games
            .getValue(KEY)
            .problem

    @Test
    fun damagedNoteCountsAsNone() {
        File(root, "a.sav").writeText("old a")
        val kept = waiting("a.sav")
        File(root, "a.sav").writeText("half")
        // Cut short, as on the full disk that made the restore fail.
        File(kept, "left.json").writeText("{\"${root.path}/a.sa")
        pending()
        assertEquals("old a", File(root, "a.sav").readText())
        assertFalse(stillWaiting())
    }

    @Test
    fun copyThatIsGoneOrDamagedIsReportedAndWaitedForNoLonger() {
        File(root, "a.sav").writeText("old a")
        waiting("a.sav").deleteRecursively()
        File(root, "a.sav").writeText("half")
        assertEquals(PutBacks.Done(lost = listOf(GAME)), pending())
        assertFalse(stillWaiting())
        assertNotNull(
            records
                .read()
                .games
                .getValue(KEY)
                .problem,
        )

        File(waiting("a.sav"), "manifest.json").writeText("{")
        assertEquals(PutBacks.Done(lost = listOf(GAME)), pending())
        File(waiting("a.sav"), "a.sav").delete()
        assertEquals(PutBacks.Done(lost = listOf(GAME)), pending())
        assertEquals("half", File(root, "a.sav").readText())
        assertEquals(PutBacks.Done(), pending())
    }

    /** What the stopped restore left stays, so sigil has to know it for a mix and not the player's save. */
    @Test
    fun aLostCopyLeavesSigilsWordThatTheRestoreDidntFinish() {
        val key = SigilStateKey(PKG, "gba", "mgba")
        val unfinished = mapOf(KEY to UnfinishedRestore(key, "bWl4"))
        File(root, "a.sav").writeText("old a")
        waiting("a.sav").deleteRecursively()
        records.update { it.copy(unfinished = unfinished) }
        pending()
        assertEquals(mapOf(key to "bWl4"), records.read().sigilState)
        assertEquals(emptyMap(), records.read().unfinished)

        waiting("a.sav")
        records.update { it.copy(unfinished = unfinished) }
        pending()
        assertEquals(emptyMap(), records.read().sigilState)
        assertEquals(emptyMap(), records.read().unfinished)
    }

    @Test
    fun saveMadeOverAFileTheRestoreAddedIsKept() {
        // The device had no save, so the copy only holds the note. Then the app was killed.
        val kept = waiting()
        KeptCopy(kept).noteWrite("${root.path}/a.sav", added = true)
        File(root, "a.sav").writeText("played on")
        val done = pending()
        assertEquals(PutBacks.Done(replaced = listOf(GAME)), done)
        assertTrue("under Older saves of the game" in done.note().orEmpty(), done.note())
        assertFalse(File(root, "a.sav").exists())
        val copy = safety.of(GAME).single()
        assertEquals("played on", File(copy.folder, "a.sav").readText())
        assertFalse(stillWaiting())
    }

    /** A power cut can leave a copy at its full length without its bytes. */
    @Test
    fun copyWhoseBytesAreWrongIsNotPutBack() {
        File(root, "a.sav").writeText("old a")
        val kept = waiting("a.sav")
        File(root, "a.sav").writeText("half")
        File(kept, "a.sav").writeText("\u0000".repeat("old a".length))
        assertEquals(PutBacks.Done(lost = listOf(GAME)), pending())
        assertEquals("half", File(root, "a.sav").readText())
        // A short one isn't offered under Older saves either.
        File(kept, "a.sav").writeText("ol")
        assertEquals(emptyList(), safety.of(GAME))
    }

    @Test
    fun copyFromBeforeSealsStillGoesBack() {
        File(root, "a.sav").writeText("old a")
        val kept = waiting("a.sav")
        File(kept, "manifest.json").writeText("""{"game":"$GAME","root":"${root.path}","paths":["a.sav"]}""")
        File(root, "a.sav").writeText("half")
        pending()
        assertEquals("old a", File(root, "a.sav").readText())
    }

    @Test
    fun filesFromOutsideTheRootGoBackToo() {
        val outside = File(dir, "elsewhere/own.mcd").apply { parentFile.mkdirs() }
        outside.writeText("own card")
        val kept = waiting()
        runBlocking { KeptCopy(kept).add(listOf(outside.path), access::copy) }
        KeptCopy(kept).noteWrite(outside.path, added = false)
        outside.writeText("half")
        assertEquals(listOf("own.mcd"), safety.of(GAME).single().fileNames)
        pending()
        assertEquals("own card", outside.readText())
    }

    @Test
    fun nothingToTellIsNoNote() {
        assertNull(PutBacks.Done().note())
        assertTrue("is gone" in PutBacks.Done(lost = listOf(GAME)).note().orEmpty())
    }

    private companion object {
        const val PKG = "org.emu"
        const val GAME = "/g/a.gba"
        val KEY = GameKey(PKG, GAME)
    }

    @Test
    fun aCopyOfFilesOnACardThatIsOutWaitsForTheCard() {
        File(root, "a.sav").writeText("old")
        val kept = waiting("a.sav")
        File(root, "a.sav").writeText("half")
        val card = "/storage/1234-ABCD"
        val manifest = File(kept, "manifest.json")
        manifest.writeText(manifest.readText().replace(root.path, "$card/saves"))
        var isIn = false
        val onCard =
            object : SaveRootAccess by access {
                private fun at(path: String) = path.replace("$card/saves", root.path)

                override suspend fun exists(path: String) = isIn && (path == card || access.exists(at(path)))

                override suspend fun sha256(path: String) = access.sha256(at(path))

                override suspend fun copy(
                    path: String,
                    into: File,
                ) = access.copy(at(path), into)

                override suspend fun write(
                    path: String,
                    from: File,
                ) = access.write(at(path), from)
            }
        runBlocking { putBacks.noteLeft(KeptCopy(kept), onCard) }
        assertFalse(File(kept, "left.json").exists())
        assertEquals(PutBacks.Done(), pending(onCard))
        assertTrue(stillWaiting())
        isIn = true
        pending(onCard)
        assertFalse(stillWaiting())
        assertEquals("old", File(root, "a.sav").readText())
    }

    /** A copy names a file below the save root, also when a setting has it on the card. */
    @Test
    fun aCopyOfAFolderThatASettingPutOnTheCardWaitsForItToo() {
        File(root, "nand").mkdirs()
        File(root, "nand/a.sav").writeText("old")
        val kept = waiting("nand/a.sav")
        val card = "/storage/1234-ABCD"
        var isIn = false
        val store = File(root, "nand")
        val device =
            object : SaveRootAccess by access {
                private fun at(path: String) = path.replace("$card/nand", store.path)

                override suspend fun exists(path: String) =
                    if (path.startsWith(card)) isIn && (path == card || access.exists(at(path))) else false

                override suspend fun sha256(path: String) = access.sha256(at(path))

                override suspend fun copy(
                    path: String,
                    into: File,
                ) = access.copy(at(path), into)

                override suspend fun write(
                    path: String,
                    from: File,
                ) = access.write(at(path), from)
            }
        val routed = Redirects(mapOf("nand" to "$card/nand")).over(device, root.path)
        File(store, "a.sav").writeText("half")
        runBlocking { putBacks.noteLeft(KeptCopy(kept), routed) }
        assertEquals(PutBacks.Done(), pending(routed))
        assertTrue(stillWaiting())
        isIn = true
        pending(routed)
        assertFalse(stillWaiting())
        assertEquals("old", File(store, "a.sav").readText())
    }
}
