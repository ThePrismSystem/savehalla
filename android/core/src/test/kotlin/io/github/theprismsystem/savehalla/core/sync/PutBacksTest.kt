package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SigilStateKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.UnfinishedRestore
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
    private val safety = SafetyCopies(File(dir, "safety"), { 1L })
    private val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    private val putBacks = PutBacks(safety, records)
    private val access = LocalRootAccess()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    /** A copy of [paths] waiting to go back, as a restore under way leaves it. */
    private fun waiting(vararg paths: String): File {
        val kept =
            runBlocking {
                safety.open(GAME, root.path, paths.toList()) { path, into -> File(path).copyTo(into) }.folder
            }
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
        assertEquals(emptyList(), pending())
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
        assertEquals(emptyList(), pending(unreadable))
        assertTrue(stillWaiting())
        assertEquals("half", File(root, "a.sav").readText())
    }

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
        assertEquals(listOf(GAME), pending())
        assertFalse(stillWaiting())
        assertNotNull(
            records
                .read()
                .games
                .getValue(KEY)
                .problem,
        )

        File(waiting("a.sav"), "manifest.json").writeText("{")
        assertEquals(listOf(GAME), pending())
        File(waiting("a.sav"), "a.sav").delete()
        assertEquals(listOf(GAME), pending())
        assertEquals("half", File(root, "a.sav").readText())
        assertEquals(emptyList(), pending())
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

    private companion object {
        const val PKG = "org.emu"
        const val GAME = "/g/a.gba"
        val KEY = GameKey(PKG, GAME)
    }
}
