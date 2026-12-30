package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class LostSavesTest {
    private val settings = Settings(serverUrl = "http://romm", deviceId = "dev-1", backupStarted = true)
    private val asked = mutableListOf<Pair<List<Int>, String>>()
    private var listed = emptyList<RommSave>()

    private val source =
        object : SaveSource {
            override suspend fun saves(
                romIds: List<Int>,
                slot: String,
                deviceId: String,
            ): List<RommSave> = listed.also { asked += romIds to slot }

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
    ): BackupPlan = runBlocking { plan.withLost(source, targets, records.mapKeys { it.key.game.path }, settings) }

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
        listed =
            listOf(
                RommSave(1, "a", "Thor", "", null, 1, null, null),
                RommSave(2, "b", "Thor", "", "abc", 2, null, null),
            )
        val targets = listOf(gone, there, changed, noFiles, noHash, noSlot, noRecord, rematched)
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
            )
        val result = lost(plan, targets, records)
        assertEquals(listOf(changed, gone), result.collect)
        assertEquals(setOf(gone.game.path), result.force)
        assertEquals(listOf(listOf(1, 2) to "Thor"), asked)
    }

    @Test
    fun nothingIsAskedWithoutABackup() {
        val plan = planOf(game(1))
        val records = mapOf("/g/1" to GameRecord(romId = 1, contentHash = "a", slot = "Thor"))
        runBlocking {
            assertSame(plan, plan.withLost(null, listOf(game(1)), records, settings))
            assertSame(plan, plan.withLost(source, listOf(game(1)), records, settings.copy(backupStarted = false)))
            assertSame(plan, plan.withLost(source, listOf(game(1)), records, Settings()))
        }
        assertEquals(emptyList(), asked)
    }
}
