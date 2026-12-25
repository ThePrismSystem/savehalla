package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.entry
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gale
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.snapshot
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.definitions.pathOf
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BackupPlannerTest {
    private val hashed = mutableListOf<String>()
    private var hashOf: (String) -> String = { "new" }
    private val planner =
        BackupPlanner { path ->
            hashed += path
            hashOf(path)
        }
    private val state = "StateSaves/GSHE01.s01"

    private fun record(
        romId: Int,
        vararg entries: FileEntry,
        states: Map<String, StateRecord> = emptyMap(),
    ) = GameRecord(romId, entries.associateBy { it.path }, "hash", 5, states, null)

    private fun plan(
        targets: List<GameTarget>,
        located: Map<String, List<String>>,
        now: SaveSnapshot,
        records: Map<String, GameRecord> = emptyMap(),
    ) = runBlocking { planner.plan(dolphin, targets, located, now, records) }

    @Test
    fun stateIsFoundByItsRuleAndSlot() {
        val (rule, slot) = assertNotNull(dolphin.stateSlot("GSHE01.s02", gshe))
        assertEquals(2, slot)
        assertEquals("StateSaves/GSHE01.s02", rule.pathOf("GSHE01.s02"))
        // A rule without a folder keeps its states in the save root itself.
        assertEquals("GSHE01.s02", rule.copy(folder = "").pathOf("GSHE01.s02"))
    }

    @Test
    fun gameWithoutAnIdHasNoStates() {
        // Dolphin names states after the game's ID, so without one nothing can be matched.
        val unknown = gshe.copy(game = gshe.game.copy(identity = null))
        assertNull(dolphin.stateSlot("GSHE01.s02", unknown))
    }

    @Test
    fun firstRunCollectsGamesWithSaves() {
        val plan = plan(listOf(gshe), mapOf(gshe.game.path to listOf(gci(gshe))), snapshot(entry(gci(gshe))))
        assertEquals(listOf(gshe), plan.collect)
        assertEquals(mapOf(gci(gshe) to entry(gci(gshe))), plan.entries[gshe.game.path])
    }

    @Test
    fun firstRunSkipsGamesWithoutSaves() {
        val plan =
            plan(
                listOf(gshe, gale),
                mapOf(gshe.game.path to listOf(gci(gshe)), gale.game.path to emptyList()),
                snapshot(entry(gci(gshe))),
            )
        assertEquals(listOf(gshe), plan.collect)
    }

    @Test
    fun unchangedPathsAreSkipped() {
        val plan =
            plan(
                listOf(gshe),
                mapOf(gshe.game.path to listOf(gci(gshe))),
                snapshot(entry(gci(gshe))),
                mapOf(gshe.game.path to record(1, entry(gci(gshe)))),
            )
        assertEquals(emptyList(), plan.collect)
    }

    @Test
    fun changedPathIsCollected() {
        val plan =
            plan(
                listOf(gshe),
                mapOf(gshe.game.path to listOf(gci(gshe))),
                snapshot(entry(gci(gshe), mtime = 2)),
                mapOf(gshe.game.path to record(1, entry(gci(gshe), mtime = 1))),
            )
        assertEquals(listOf(gshe), plan.collect)
    }

    @Test
    fun newFileOfAGameIsCollected() {
        val second = "GC/USA/Card A/01-GSHE-Extra.gci"
        val plan =
            plan(
                listOf(gshe),
                mapOf(gshe.game.path to listOf(gci(gshe), second)),
                snapshot(entry(gci(gshe)), entry(second)),
                mapOf(gshe.game.path to record(1, entry(gci(gshe)))),
            )
        assertEquals(listOf(gshe), plan.collect)
    }

    @Test
    fun gameMatchedToAnotherRomIsCollected() {
        val plan =
            plan(
                listOf(gshe),
                mapOf(gshe.game.path to listOf(gci(gshe))),
                snapshot(entry(gci(gshe))),
                mapOf(gshe.game.path to record(9, entry(gci(gshe)))),
            )
        assertEquals(listOf(gshe), plan.collect)
    }

    @Test
    fun sharedCardChangeCollectsEveryGameOnIt() {
        val card = "GC/MemoryCardA.USA.raw"
        val plan =
            plan(
                listOf(gshe, gale),
                mapOf(gshe.game.path to listOf(card), gale.game.path to listOf(card)),
                snapshot(entry(card, mtime = 2)),
                mapOf(gshe.game.path to record(1, entry(card)), gale.game.path to record(2, entry(card))),
            )
        assertEquals(listOf(gshe, gale), plan.collect)
    }

    @Test
    fun stateWithNewHashIsPlanned() {
        val synced = record(1, entry(state, mtime = 1), states = mapOf(state to StateRecord(1, "old")))
        val plan =
            plan(
                listOf(gshe),
                emptyMap(),
                snapshot(entry(state, mtime = 2)),
                mapOf(gshe.game.path to synced),
            )
        assertEquals(listOf(StateTarget(gshe, 1, state, "new", entry(state, mtime = 2))), plan.states)
    }

    @Test
    fun stateWithSameHashIsNot() {
        hashOf = { "old" }
        val synced = record(1, entry(state, mtime = 1), states = mapOf(state to StateRecord(1, "old")))
        val plan =
            plan(
                listOf(gshe),
                emptyMap(),
                snapshot(entry(state, mtime = 2)),
                mapOf(gshe.game.path to synced),
            )
        assertEquals(emptyList(), plan.states)
        assertEquals(listOf(state), hashed)
    }

    @Test
    fun untouchedStateFileIsNotHashed() {
        val plan =
            plan(
                listOf(gshe),
                emptyMap(),
                snapshot(entry(state)),
                mapOf(gshe.game.path to record(1, entry(state), states = mapOf(state to StateRecord(1, "old")))),
            )
        assertEquals(emptyList(), plan.states)
        assertEquals(emptyList(), hashed)
    }

    @Test
    fun stateOfAGameWithoutARecordIsPlanned() {
        val plan = plan(listOf(gshe), emptyMap(), snapshot(entry(state)))
        assertEquals(listOf(StateTarget(gshe, 1, state, "new", entry(state))), plan.states)
    }

    @Test
    fun stateOfOtherGameIsIgnored() {
        val plan =
            plan(
                listOf(gshe),
                emptyMap(),
                snapshot(entry("StateSaves/GALE01.s01"), entry("StateSaves/deep/GSHE01.s02")),
            )
        assertEquals(emptyList(), plan.states)
        assertEquals(emptyList(), hashed)
    }

    @Test
    fun stateFilesListEveryMatchedSlot() {
        val plan =
            plan(
                listOf(gshe),
                emptyMap(),
                snapshot(entry(state), entry("StateSaves/GSHE01.s02"), entry("StateSaves/GALE01.s01")),
                mapOf(gshe.game.path to record(1, entry(state), states = mapOf(state to StateRecord(1, "hash")))),
            )
        assertEquals(mapOf(state to 1, "StateSaves/GSHE01.s02" to 2), plan.stateFiles[gshe.game.path])
    }

    /** PCSX2 names a state after the game's version too, so a patched game has a second state in the slot. */
    @Test
    fun twoStatesInOneSlotAreBothBackedUp() {
        val rule = StateRule("sstates", "^(?<id>[^ ]+) \\((?<crc>\\w+)\\)\\.(?<slot>\\d+)\\.p2s$", IdForm.TITLE_ID)
        val files = listOf("sstates/47534845 (AAAAAAAA).01.p2s", "sstates/47534845 (BBBBBBBB).01.p2s")
        val now = snapshot(*files.map(::entry).toTypedArray())
        val plan =
            runBlocking { planner.plan(dolphin.copy(states = listOf(rule)), listOf(gshe), emptyMap(), now, emptyMap()) }
        assertEquals(files, plan.states.map { it.path })
        assertEquals(mapOf(files[0] to 1, files[1] to 1), plan.stateFiles[gshe.game.path])
    }

    @Test
    fun aSavePutBackByThePlayerIsCollectedThoughItsFilesLookTheSame() {
        val restored = record(1, entry(gci(gshe))).copy(putBackHere = true)
        val located = mapOf(gshe.game.path to listOf(gci(gshe)))
        val records = mapOf(gshe.game.path to restored)
        assertEquals(listOf(gshe), plan(listOf(gshe), located, snapshot(entry(gci(gshe))), records).collect)
    }
}
