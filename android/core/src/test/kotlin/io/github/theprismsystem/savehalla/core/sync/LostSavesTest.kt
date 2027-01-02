package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.CopyOf
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.SameSaves
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LostSavesTest {
    private val settings = Settings(serverUrl = "http://romm", deviceId = "dev-1", backupStarted = true)
    private val asked = mutableListOf<Pair<List<Int>, String>>()
    private var listed = emptyList<RommSave>()
    private var failure: RommException? = null

    private val source =
        object : SaveSource {
            override suspend fun saves(
                romIds: List<Int>,
                slot: String,
                deviceId: String,
            ): List<RommSave> {
                failure?.let { throw it }
                return listed.also { asked += romIds to slot }
            }

            override suspend fun states(romIds: List<Int>): List<RommState> = error("not asked")

            override suspend fun downloadSave(
                id: Int,
                deviceId: String,
                into: File,
            ) = error("not asked")

            override suspend fun downloadState(
                id: Int,
                into: File,
            ) = error("not asked")
        }

    private fun game(romId: Int) = GameTarget(LocalGame("/g/$romId", 1, 1, null, null, null), romId, "/g/$romId")

    private fun planOf(
        vararg withSave: GameTarget,
        collect: List<GameTarget> = emptyList(),
    ): BackupPlan {
        val entries = withSave.associate { it.game.path to mapOf("save" to FileEntry("save", false, 1, 1)) }
        return BackupPlan(collect, emptyList(), entries)
    }

    private fun lost(
        plan: BackupPlan,
        targets: List<GameTarget>,
        records: Map<GameTarget, GameRecord>,
    ): BackupPlan =
        runBlocking { plan.withLost(source, targets, records.mapKeys { it.key.game.path }, settings, "eden").first }

    @Test
    fun onlyUnchangedSavesThatWentUpAreLookedFor() {
        val sent = GameRecord(romId = 1, contentHash = "ABC", slot = "Thor")
        val gone = game(1)
        val there = game(2)
        val changed = game(3)
        val noFiles = game(4)
        val noHash = game(5)
        val noSlot = game(6)
        val noRecord = game(7)
        val rematched = game(8)
        val copied = game(9)
        listed =
            listOf(
                RommSave(1, "a", "Thor", "", null, 1, null, null),
                RommSave(2, "b", "Thor", "", "abc", 2, null, null),
            )
        val targets = listOf(gone, there, changed, noFiles, noHash, noSlot, noRecord, rematched, copied)
        val plan = planOf(*(targets - noFiles).toTypedArray(), collect = listOf(changed))
        val records =
            mapOf(
                gone to sent,
                there to sent.copy(romId = 2),
                changed to sent.copy(romId = 3),
                noFiles to sent.copy(romId = 4),
                noHash to sent.copy(romId = 5, contentHash = null),
                noSlot to sent.copy(romId = 6, slot = null),
                rematched to sent.copy(romId = 99),
                copied to sent.copy(romId = 9, copyOf = CopyOf("org.other", "def", null, "def")),
            )
        val result = lost(plan, targets, records)
        assertEquals(listOf(changed, gone), result.collect)
        assertEquals(setOf(gone.game.path), result.force)
        assertEquals(listOf(listOf(1, 2) to "Thor"), asked)
    }

    @Test
    fun onlyAFailureThatStaysIsTold() {
        val plan = planOf(game(1))
        val records = mapOf("/g/1" to GameRecord(romId = 1, contentHash = "a", slot = "Thor"))

        fun told(e: RommException): String? {
            failure = e
            val (lost, told) = runBlocking { plan.withLost(source, listOf(game(1)), records, settings, "eden") }
            assertEquals(emptyList(), lost.collect)
            return told
        }
        assertNull(told(RommException.Unreachable(IOException("down"))))
        assertTrue("422" in told(RommException.Http(422, "slot")).orEmpty())
    }

    @Test
    fun nothingIsAskedWithoutABackup() {
        val plan = planOf(game(1))
        val records = mapOf("/g/1" to GameRecord(romId = 1, contentHash = "a", slot = "Thor"))
        val off = settings.copy(backupStarted = false)
        runBlocking {
            assertSame(plan, plan.withLost(null, listOf(game(1)), records, settings, "eden").first)
            assertSame(plan, plan.withLost(source, listOf(game(1)), records, off, "eden").first)
            assertSame(plan, plan.withLost(source, listOf(game(1)), records, Settings(), "eden").first)
        }
        assertEquals(emptyList(), asked)
    }

    @Test
    fun aSaveOfAnotherEmulatorIsSentAsItsOwnAgain() {
        val game = game(1).let { it.copy(game = it.game.copy(platform = "switch")) }
        val record = GameRecord(romId = 1, contentHash = "abc", slot = "Thor", syncedLayout = "peanuts")
        listed = listOf(RommSave(1, "a", "Thor", "", "abc", 1, "peanuts", null))
        val same = settings.copy(sameSaves = SameSaves(all = true))
        val known = mapOf(game.game.path to record)

        fun sent(settings: Settings) =
            runBlocking { planOf(game).withLost(source, listOf(game), known, settings, "eden").first }.collect
        assertEquals(emptyList(), sent(same))
        assertEquals(listOf(game), sent(settings))
        val own = mapOf(game to record.copy(syncedLayout = "eden"))
        assertEquals(emptyList(), lost(planOf(game), listOf(game), own).collect)
    }
}
