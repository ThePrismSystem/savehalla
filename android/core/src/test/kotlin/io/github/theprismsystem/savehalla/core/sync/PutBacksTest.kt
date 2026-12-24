package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.recordKey
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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

    @Test
    fun fileTheRestoreRemovedComesBack() {
        File(root, "a.sav").writeText("old a")
        File(root, "b.sav").writeText("old b")
        val kept =
            runBlocking {
                safety.keep(GAME, root.path, listOf("a.sav", "b.sav")) { path, into -> File(path).copyTo(into) }
            }!!
        // The restore rewrote one file and removed the other, then stopped.
        File(root, "a.sav").writeText("half")
        File(root, "b.sav").delete()
        runBlocking { putBacks.noteLeft(kept, access) }
        records.write(
            SyncRecords(
                mapOf(
                    recordKey(PKG, GAME) to GameRecord(1, pkg = PKG, lastError = "stopped", pendingPutBack = kept.path),
                ),
            ),
        )
        runBlocking { putBacks.pending(PKG, access) }
        assertEquals("old a", File(root, "a.sav").readText())
        assertEquals("old b", File(root, "b.sav").readText())
        assertNull(records.read().games[recordKey(PKG, GAME)]?.pendingPutBack)
    }

    private companion object {
        const val PKG = "org.emu"
        const val GAME = "/g/a.gba"
    }
}
