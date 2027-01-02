package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.entry
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.backup.StateTarget
import io.github.theprismsystem.savehalla.core.backup.UnreadableState
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.RommTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TwoWayPlannerTest {
    private val planner = TwoWayPlanner(dolphin, DEVICE)

    private fun save(
        hash: String?,
        id: Int = 70,
        emulator: String? = LAYOUT,
        updatedAt: String = "2026-12-22T10:00:00",
    ) = RommSave(id, "save.zip", "autosave", updatedAt, hash, 1, emulator, "other")

    private fun state(
        name: String,
        hash: String?,
        id: Int = 5,
        emulator: String? = LAYOUT,
        origin: String = "other",
    ) = RommState(id, name, "2026-12-22T10:00:00", 1, hash, emulator, origin)

    private fun record(
        hash: String? = "synced",
        slot: String? = "autosave",
        states: Map<String, StateRecord> = emptyMap(),
    ) = GameRecord(1, contentHash = hash, slot = slot, states = states)

    private fun decide(
        record: GameRecord? = record(),
        saves: List<RommSave> = emptyList(),
        states: List<RommState> = emptyList(),
        here: Here = Here(),
    ): List<GameDecision> {
        val plan =
            BackupPlan(
                if (here.changed) listOf(gshe) else emptyList(),
                here.changedStates,
                here.entries,
                mapOf(gshe.game.path to here.stateFiles),
                unreadable = here.unreadable.map { UnreadableState(gshe, it) },
            )
        val records = listOfNotNull(record?.let { gshe.game.path to it }).toMap()
        return planner.decide(listOf(gshe), plan, records, RemoteView.of(saves, states, LAYOUT, setOf("p", null)))
    }

    /** What the backup plan found on the device. */
    private data class Here(
        val changed: Boolean = false,
        val entries: Map<String, Map<String, FileEntry>> =
            mapOf(gshe.game.path to mapOf(gci(gshe) to entry(gci(gshe)))),
        val changedStates: List<StateTarget> = emptyList(),
        val stateFiles: Map<String, Int> = emptyMap(),
        val unreadable: List<String> = emptyList(),
    )

    @Test
    fun aStateWithoutAMakerIsNotForAnEmulatorThatCameLater() {
        val states = listOf(state("GSHE01.s01", "r2"))
        val all = DefinitionLoader.loadAll()

        fun seen(
            id: String,
            maker: String?,
        ) = all.single { it.id == id }.let { definition ->
            val makers = definition.usableMakers(definition.packages.first())
            RemoteView.of(emptyList(), states.map { it.copy(maker = maker) }, LAYOUT, makers)
        }
        assertEquals(1, seen("watermelonds", null).states.size)
        assertEquals(0 to 1, seen("melonds", null).let { it.states.size to it.othersStates.size })
        assertEquals(1, seen("melonds", "melonds").states.size)
    }

    /** A newer sigil can give another hash for the same save, as for the PSP games whose game data it leaves out. */
    @Test
    fun aSaveThatIsPackedInAnotherWayGoesUpOverTheOneThisDeviceSent() {
        val here = Here(changed = true)
        val own = decide(record("before"), saves = listOf(save("before")), here = here)
        assertEquals(SyncAction.UPLOAD, single(own).save)
        val theirs = decide(record("before"), saves = listOf(save("played elsewhere")), here = here)
        assertEquals(SyncAction.CONFLICT, single(theirs).save)
    }

    @Test
    fun stateThatCantBeReadIsLeftAlone() {
        val synced = record(states = mapOf(path(1) to StateRecord(1, "sha1", "r1")))
        val here = Here(stateFiles = mapOf(path(1) to 1), unreadable = listOf(path(1)))
        assertEquals(
            emptyList(),
            single(decide(synced, states = listOf(state("GSHE01.s01", "r2")), here = here)).states,
        )
    }

    @Test
    fun unchangedStateIsNotSentAgainOverAnotherCores() {
        val synced = record(states = mapOf(path(1) to StateRecord(1, "sha1", "r1")))
        val theirs = listOf(state("GSHE01.s01", "r2", emulator = "retroarch_dolphin"))
        val here = Here(stateFiles = mapOf(path(1) to 1))
        assertEquals(SyncAction.NOTHING, single(decide(synced, states = theirs, here = here)).states.single().action)
        // One the player made since then goes up.
        val changed = here.copy(changedStates = listOf(changedState(1)))
        assertEquals(SyncAction.UPLOAD, single(decide(synced, states = theirs, here = changed)).states.single().action)
    }

    @Test
    fun aStateOfAnEmulatorThatCannotShareItIsNotPulled() {
        val synced = record(states = mapOf(path(1) to StateRecord(1, "sha1", "r1")))
        val plan =
            BackupPlan(
                emptyList(),
                emptyList(),
                Here().entries,
                mapOf(gshe.game.path to mapOf(path(1) to 1)),
            )

        fun action(maker: String?) =
            planner
                .decide(
                    listOf(gshe),
                    plan,
                    mapOf(gshe.game.path to synced),
                    RemoteView.of(
                        emptyList(),
                        listOf(state("GSHE01.s01", "r2").copy(maker = maker)),
                        LAYOUT,
                        setOf("dolphin", null),
                    ),
                ).single()
                .states
                .single()
                .action
        assertEquals(SyncAction.NOTHING, action("dolphincs"))
        assertEquals(SyncAction.DOWNLOAD, action("dolphin"))
        // An earlier version of SaveHalla sent it, so nothing tells which emulator made it.
        assertEquals(SyncAction.DOWNLOAD, action(null))
    }

    private fun single(decisions: List<GameDecision>): GameDecision = decisions.single()

    private fun changedState(slot: Int) = StateTarget(gshe, slot, path(slot), "sha$slot-new", entry(path(slot)))

    private fun path(slot: Int) = "StateSaves/GSHE01.s0$slot"

    @Test
    fun newerInRommIsADownload() {
        val newer = save("new")
        val synced = save("synced", id = 69, updatedAt = "2026-12-22T09:00:00")
        val decision = single(decide(saves = listOf(synced, newer)))
        assertEquals(SyncAction.DOWNLOAD, decision.save)
        assertEquals(newer, decision.remoteSave)
    }

    @Test
    fun aSavePulledWithoutRommsHashIsKnownByItsId() {
        // RomM gave no hash, so the save this device pulled is recognized by RomM's ID for it.
        val pulled = GameRecord(1, slot = "autosave", pulledSaveId = 70)
        assertEquals(SyncAction.NOTHING, single(decide(pulled, listOf(save(null, id = 70)))).save)
        assertEquals(SyncAction.DOWNLOAD, single(decide(pulled, listOf(save(null, id = 70), save(null, id = 71)))).save)
    }

    @Test
    fun changedHereIsAnUpload() {
        assertEquals(
            SyncAction.UPLOAD,
            single(decide(saves = listOf(save("synced")), here = Here(changed = true))).save,
        )
    }

    @Test
    fun bothChangedIsAConflict() {
        assertEquals(SyncAction.CONFLICT, single(decide(saves = listOf(save("new")), here = Here(changed = true))).save)
    }

    @Test
    fun sameOnBothSidesIsNothing() {
        assertEquals(SyncAction.NOTHING, single(decide(saves = listOf(save("synced")))).save)
    }

    @Test
    fun aSaveSyncedInAnotherSlotIsNoBase() {
        val backedUp = record(hash = "mine", slot = "Thor")
        assertEquals(SyncAction.CONFLICT, single(decide(backedUp, saves = listOf(save("theirs")))).save)
        assertEquals(SyncAction.NOTHING, single(decide(backedUp, saves = listOf(save("mine")))).save)
    }

    @Test
    fun missingInRommIsAnUpload() {
        assertEquals(SyncAction.UPLOAD, single(decide()).save)
    }

    @Test
    fun saveFromAnotherEmulatorIsIgnored() {
        val decision = single(decide(saves = listOf(save("new", emulator = "retroarch_dolphin"))))
        assertEquals(SyncAction.UPLOAD, decision.save)
        assertNull(decision.remoteSave)
    }

    @Test
    fun newestOfSeveralCounts() {
        val older = save("old", id = 60, updatedAt = "2026-12-21T10:00:00")
        val newer = save("synced", id = 70, updatedAt = "2026-12-22T10:00:00")
        assertEquals(SyncAction.NOTHING, single(decide(saves = listOf(newer, older))).save)
    }

    @Test
    fun noSaveHereIsADownload() {
        val decision = single(decide(null, saves = listOf(save("theirs")), here = Here(entries = emptyMap())))
        assertEquals(SyncAction.DOWNLOAD, decision.save)
    }

    @Test
    fun gameWithNothingOnEitherSideIsLeftOut() {
        assertEquals(emptyList(), decide(null, here = Here(entries = emptyMap())))
    }

    @Test
    fun stateSlotsAreDecidedOneByOne() {
        val decision =
            single(
                decide(
                    record(
                        states =
                            mapOf(
                                path(1) to StateRecord(1, "sha1", "r1"),
                                path(2) to StateRecord(2, "sha2", "r2"),
                            ),
                    ),
                    saves = listOf(save("synced")),
                    states =
                        listOf(
                            state("GSHE01.s01", "r1-new", id = 1),
                            state("GSHE01.s02", "r2", id = 2),
                            state("GSHE01.s03", "r3", id = 3),
                        ),
                    here =
                        Here(
                            changedStates = listOf(changedState(2)),
                            stateFiles = mapOf(path(1) to 1, path(2) to 2),
                        ),
                ),
            )
        assertEquals(
            listOf(
                StateDecision(1, path(1), SyncAction.DOWNLOAD, state("GSHE01.s01", "r1-new", id = 1)),
                StateDecision(2, path(2), SyncAction.UPLOAD, state("GSHE01.s02", "r2", id = 2)),
                StateDecision(3, path(3), SyncAction.DOWNLOAD, state("GSHE01.s03", "r3", id = 3)),
            ),
            decision.states,
        )
    }

    @Test
    fun stateNamedAfterTheGameMatches() {
        // RetroArch and melonDS name a state after the game's file, not an ID inside it.
        val rule = StateRule("states", "^(?<id>.+)\\.state(?<slot>\\d*)$", IdForm.CONTENT_STEM)
        val planner = TwoWayPlanner(dolphin.copy(states = listOf(rule)), DEVICE)
        val quest = gshe.copy(contentPath = "/roms/Quest (USA).iso")
        val here = "states/Quest (USA).state1"
        val theirs = state("Quest (USA).state1", "r1-new")
        val plan =
            BackupPlan(
                emptyList(),
                emptyList(),
                mapOf(quest.game.path to mapOf(gci(gshe) to entry(gci(gshe)))),
                mapOf(quest.game.path to mapOf(here to 1)),
            )
        val synced = record(states = mapOf(here to StateRecord(1, "sha1", "r1")))
        val decision =
            planner
                .decide(
                    listOf(quest),
                    plan,
                    mapOf(quest.game.path to synced),
                    RemoteView.of(
                        listOf(save("synced")),
                        listOf(theirs, state("Other Game.state2", "r2", id = 6)),
                        LAYOUT,
                        setOf("p", null),
                    ),
                ).single()
        assertEquals(listOf(StateDecision(1, here, SyncAction.DOWNLOAD, theirs)), decision.states)
    }

    @Test
    fun stateChangedOnBothSidesIsAConflict() {
        val decision =
            single(
                decide(
                    record(states = mapOf(path(1) to StateRecord(1, "sha1", "r1"))),
                    states = listOf(state("GSHE01.s01", "r1-new")),
                    here = Here(changedStates = listOf(changedState(1)), stateFiles = mapOf(path(1) to 1)),
                ),
            )
        assertEquals(SyncAction.CONFLICT, decision.states.single().action)
    }

    @Test
    fun stateFromAnotherEmulatorIsIgnored() {
        val decision =
            single(decide(states = listOf(state("GSHE01.s01", "r1", emulator = "retroarch_dolphin"))))
        assertEquals(emptyList(), decision.states)
    }

    @Test
    fun stateOfAnotherGameIsIgnored() {
        assertEquals(emptyList(), single(decide(states = listOf(state("GALE01.s01", "r1")))).states)
    }

    @Test
    fun stateThisDeviceUploadedBeforeIsItsBase() {
        val backedUp = record(states = mapOf(path(1) to StateRecord(1, "sha1")))
        val ours = state("GSHE01.s01", "r1", origin = DEVICE)
        val theirs = state("GSHE01.s01", "r1", origin = "other")
        val files = mapOf(path(1) to 1)
        assertEquals(
            SyncAction.NOTHING,
            single(decide(backedUp, states = listOf(ours), here = Here(stateFiles = files))).states.single().action,
        )
        assertEquals(
            SyncAction.DOWNLOAD,
            single(decide(backedUp, states = listOf(theirs), here = Here(stateFiles = files))).states.single().action,
        )
    }

    @Test
    fun stateNeverSyncedOnBothSidesIsAConflict() {
        val decision =
            single(
                decide(
                    record(),
                    states = listOf(state("GSHE01.s01", "r1")),
                    here = Here(changedStates = listOf(changedState(1)), stateFiles = mapOf(path(1) to 1)),
                ),
            )
        assertEquals(SyncAction.CONFLICT, decision.states.single().action)
    }

    /** RomM's state is of another version of the game, so it goes beside this one, not over it. */
    @Test
    fun aStateOfAnotherVersionInTheSameSlotIsItsOwn() {
        val rule = StateRule("sstates", "^(?<id>[^ ]+) \\((?<crc>\\w+)\\)\\.(?<slot>\\d+)\\.p2s$", IdForm.TITLE_ID)
        val here = "sstates/47534845 (AAAAAAAA).01.p2s"
        val there = "47534845 (BBBBBBBB).01.p2s"
        val plan =
            BackupPlan(
                emptyList(),
                listOf(StateTarget(gshe, 1, here, "sha", entry(here))),
                stateFiles = mapOf(gshe.game.path to mapOf(here to 1)),
            )
        val remote = RemoteView.of(emptyList(), listOf(state(there, "r1")), LAYOUT, setOf("p", null))
        val decided =
            TwoWayPlanner(dolphin.copy(states = listOf(rule)), DEVICE)
                .decide(
                    listOf(gshe),
                    plan,
                    emptyMap(),
                    remote,
                )
        assertEquals(
            listOf(here to SyncAction.UPLOAD, "sstates/$there" to SyncAction.DOWNLOAD),
            decided.single().states.map { it.path to it.action },
        )
    }

    @Test
    fun aStateThatRommGotBeforeTheOneLastSyncedIsAskedAbout() {
        val remote = state("GSHE01.s01", "older")

        fun action(
            rommAt: String?,
            here: Here = Here(stateFiles = mapOf(path(1) to 1)),
        ): SyncAction {
            val known = StateRecord(1, "sha", "newer", rommAtMs = rommAt?.let(RommTime::epochMs))
            return single(decide(record(states = mapOf(path(1) to known)), states = listOf(remote), here = here))
                .states
                .single()
                .action
        }
        assertEquals(SyncAction.CONFLICT, action("2026-12-30T10:00:00"))
        assertEquals(SyncAction.DOWNLOAD, action("2026-12-20T10:00:00"))
        assertEquals(SyncAction.DOWNLOAD, action(null))
        assertEquals(SyncAction.DOWNLOAD, action("2026-12-30T10:00:00", Here()))
    }

    @Test
    fun anEmptyStateInRommIsReplaced() {
        val known = StateRecord(1, "sha", "older")
        val empty = state("GSHE01.s01", "empty").copy(sizeBytes = 0)
        val here = Here(stateFiles = mapOf(path(1) to 1))
        val decided = single(decide(record(states = mapOf(path(1) to known)), states = listOf(empty), here = here))
        assertEquals(SyncAction.UPLOAD, decided.states.single().action)
    }

    @Test
    fun aViewTellsWhetherRommStillHasTheSaveLastSynced() {
        val view = { save: RommSave -> RemoteView.of(listOf(save), emptyList(), LAYOUT, setOf(null)) }
        val listed = save("synced")
        assertFalse(view(listed.copy(emulator = "another")).lacksSaveOf(record()))
        assertTrue(view(listed.copy(contentHash = "other")).lacksSaveOf(record()))
        assertTrue(view(listed.copy(romId = 2)).lacksSaveOf(record()))
        val sameTime = record().copy(syncedSaveAt = listed.updatedAt)
        assertFalse(view(listed.copy(contentHash = "other")).lacksSaveOf(sameTime))
        assertFalse(view(listed.copy(contentHash = "other")).lacksSaveOf(record(slot = "own")))
        assertFalse(view(listed).lacksSaveOf(record(hash = null)))
        assertFalse(view(listed).lacksSaveOf(null))
    }

    @Test
    fun aStateFromAnotherFolderIsAskedAbout() {
        val here = "StateSaves/GSHE01.s01"
        val plan =
            BackupPlan(
                emptyList(),
                listOf(StateTarget(gshe, 1, here, "old", entry(here))),
                stateFiles = mapOf(gshe.game.path to mapOf(here to 1)),
            )
        val remote = state("GSHE01.s01", "r1")
        val known = GameRecord(1, states = mapOf(here to StateRecord(1, "sha", remote.version, "/card/StateSaves")))
        val run = EmulatorRun("org.emu", dolphin, "/phone", emptyList(), emptyMap())

        fun decided(
            run: EmulatorRun,
            record: GameRecord,
        ) = TwoWayPlanner(run, DEVICE)
            .decide(
                listOf(gshe),
                plan,
                mapOf(gshe.game.path to record),
                RemoteView.of(emptyList(), listOf(remote), LAYOUT, setOf("p", null)),
            ).single()
            .states
            .single()
            .action
        assertEquals(SyncAction.CONFLICT, decided(run, known))
        assertEquals(SyncAction.UPLOAD, decided(run.copy(saveRoot = "/card"), known))
        // A record of an older version doesn't say where the state was.
        val unsaid = known.copy(states = mapOf(here to StateRecord(1, "sha", remote.version)))
        assertEquals(SyncAction.UPLOAD, decided(run, unsaid))
        assertEquals(SyncAction.CONFLICT, decided(run.copy(standsIn = true), unsaid))
    }

    private companion object {
        const val DEVICE = "dev-1"
        const val LAYOUT = "dolphin_standalone"
    }
}
