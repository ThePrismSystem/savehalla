package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.askingFor
import io.github.theprismsystem.savehalla.core.games.GameRow
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.share.ShareChoice
import io.github.theprismsystem.savehalla.core.share.ShareQuestion
import io.github.theprismsystem.savehalla.core.sync.Conflict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StatusRowsTest {
    private fun rom(id: Int) = CatalogRom(id, "Game $id", "game$id.iso", "ngc", null, emptyList(), null, emptySet())

    private fun uploaded(
        at: Long,
        romId: Int = 1,
    ) = GameRecord(romId, pkg = DOLPHIN, uploadedAtMs = at)

    private fun key(path: String) = GameKey(DOLPHIN, path)

    private fun nameOf(pkg: String) = if (pkg == DOLPHIN) "Dolphin" else pkg

    private fun rows(
        records: Map<GameKey, GameRecord>,
        matches: Map<String, MatchResult> = emptyMap(),
        activity: SyncActivity = SyncActivity(),
    ) = StatusRows.from(SyncRecords(records), matches, activity, mapOf("/g/needs.iso" to DOLPHIN), ::nameOf)

    @Test
    fun needsAnswerFirst() {
        val (needs, recent) =
            rows(
                mapOf(key("/g/a.iso") to uploaded(5)),
                mapOf(
                    "/g/needs.iso" to MatchResult.Several(listOf(rom(1), rom(2))),
                    "/g/a.iso" to MatchResult.Matched(rom(3), MatchedBy.HASH),
                ),
            )
        assertEquals(
            listOf(StatusRow("/g/needs.iso", DOLPHIN, "needs", "Dolphin", RowKind.WHICH_GAME, null, null, 2)),
            needs,
        )
        val row = StatusRow("/g/a.iso", DOLPHIN, "Game 3", "Dolphin", RowKind.UPLOADED, 5, null)
        assertEquals(listOf(row), recent)
    }

    @Test
    fun everySyncedGameIsListedNewestFirst() {
        val records = (1..25).associate { key("/g/$it.iso") to uploaded(it.toLong()) }
        val (_, recent) = rows(records)
        assertEquals((25 downTo 1).map { "/g/$it.iso" }, recent.map { it.path })
        assertEquals("25", recent.first().title)
    }

    @Test
    fun oneGameInTwoEmulatorsGetsTwoRows() {
        val azahar = GameRecord(1, pkg = "io.github.lime3ds.android", uploadedAtMs = 5)
        val (_, recent) =
            rows(
                mapOf(
                    GameKey("io.github.lime3ds.android", "/g/a.3ds") to azahar,
                    GameKey("io.github.azahar_rf", "/g/a.3ds") to azahar.copy(pkg = "io.github.azahar_rf"),
                ),
            )
        assertEquals(listOf("/g/a.3ds", "/g/a.3ds"), recent.map { it.path })
        assertEquals(2, recent.map { it.key }.toSet().size)
    }

    @Test
    fun waitingWhenRetryPending() {
        val (_, recent) =
            rows(
                mapOf(key("/g/a.iso") to uploaded(5)),
                activity =
                    SyncActivity(
                        waiting =
                            mapOf(
                                key("/g/a.iso") to 900L,
                            ),
                    ),
            )
        assertEquals(RowKind.WAITING, recent.single().kind)
        assertEquals(900L, recent.single().retryAtMs)
    }

    @Test
    fun failedCarriesRetryTime() {
        val failed = mapOf(key("/g/a.iso") to uploaded(5).copy(errors = GameErrors(save = "RomM answered 400")))
        assertEquals(700L, rows(failed, activity = SyncActivity(nextCheckMs = 700L)).second.single().retryAtMs)
        val (_, waiting) =
            rows(
                failed,
                activity = SyncActivity(waiting = mapOf(key("/g/a.iso") to 300L), nextCheckMs = 700L),
            )
        assertEquals(RowKind.WAITING, waiting.single().kind)
        val (_, plain) = rows(failed)
        val row = StatusRow("/g/a.iso", DOLPHIN, "a", "Dolphin", RowKind.FAILED, 5, null)
        assertEquals(row.copy(problem = "RomM answered 400"), plain.single())
        assertNull(waiting.single().problem)
    }

    @Test
    fun uploadingWhileRunning() {
        val (_, recent) =
            rows(
                mapOf(key("/g/a.iso") to uploaded(5), key("/g/b.iso") to uploaded(9)),
                activity = SyncActivity(uploading = setOf(key("/g/a.iso"), key("/g/new.iso"))),
            )
        assertEquals(
            listOf("/g/a.iso" to RowKind.UPLOADING, "/g/new.iso" to RowKind.UPLOADING, "/g/b.iso" to RowKind.UPLOADED),
            recent.map { it.path to it.kind },
        )
        assertEquals("Dolphin", recent[1].emulator)
    }

    @Test
    fun aGameIsOnlyInRommOnceSomethingOfItSynced() {
        fun kindOf(record: GameRecord) = rows(mapOf(key("/g/a.iso") to record)).second.single().kind
        assertEquals(RowKind.QUEUED, kindOf(GameRecord(1)))
        assertEquals(RowKind.UPLOADED, kindOf(GameRecord(1, contentHash = "ab")))
        assertEquals(RowKind.UPLOADED, kindOf(GameRecord(1, states = mapOf("a.s01" to StateRecord(1, "ab")))))
        assertEquals(RowKind.UPLOADED, kindOf(GameRecord(1, pulledSaveId = 7)))
        assertEquals(RowKind.UPLOADED, kindOf(GameRecord(1, uploadedAtMs = 7)))
        // Of a restored record only the time is left.
        assertEquals(true, GameRecord(1, pulledAtMs = 7).hasSyncedSave)
        assertEquals(
            false,
            GameRecord(1, pulledAtMs = 7, states = mapOf("a.s01" to StateRecord(1, "ab"))).hasSyncedSave,
        )
        assertEquals(RowKind.DOWNLOADED, kindOf(GameRecord(1, pulledAtMs = 7)))
    }

    @Test
    fun notInRommWhenNoLongerMatched() {
        val (_, recent) = rows(mapOf(key("/g/a.iso") to uploaded(5)), mapOf("/g/a.iso" to MatchResult.NotInRomm))
        assertEquals(RowKind.NOT_IN_ROMM, recent.single().kind)
    }

    @Test
    fun matchesNameRecordedGamesAndWaitingAnswers() {
        val twins = listOf(rom(1).copy(titleId = "GSHE01"), rom(2).copy(titleId = "GSHE01"))
        val catalog = RommCatalog(twins + rom(3))
        val waiting =
            LocalGame("/g/needs.iso", 1, 1, "gamecube", GameIdentity("gamecube", "GSHE01", "GSHE", "GSHE01", 0), null)
        val records =
            SyncRecords(
                mapOf(
                    key("/g/a.iso") to uploaded(5, romId = 3),
                    key("/g/gone.iso") to uploaded(6, romId = 9),
                ),
            )
        val matches = StatusRows.matches(records, listOf(waiting), catalog, MatchAnswers())
        assertEquals(MatchResult.Matched(rom(3), MatchedBy.ID), matches["/g/a.iso"])
        assertEquals(MatchResult.NotInRomm, matches["/g/gone.iso"])
        assertEquals(MatchResult.Several(twins), matches["/g/needs.iso"])
    }

    @Test
    fun fileThatSharesItsRommGameIsAskedAboutWithThatGame() {
        val only = rom(1).copy(titleId = "GSHE01")
        val waiting =
            LocalGame("/g/two.iso", 1, 1, "gamecube", GameIdentity("gamecube", "GSHE01", "GSHE", "GSHE01", 0), null)
        val matches = StatusRows.matches(SyncRecords(), listOf(waiting), RommCatalog(listOf(only)), MatchAnswers())
        assertEquals(MatchResult.Several(listOf(only)), matches["/g/two.iso"])
    }

    @Test
    fun gameThatNeedsAnAnswerIsNotAlsoRecent() {
        val (needs, recent) =
            rows(
                mapOf(key("/g/needs.iso") to uploaded(5)),
                mapOf(
                    "/g/needs.iso" to MatchResult.Several(listOf(rom(1), rom(2))),
                ),
            )
        assertEquals(1, needs.size)
        assertEquals(emptyList(), recent)
    }

    @Test
    fun conflictsNeedAnAnswerAndLeaveRecent() {
        val save = Conflict("/g/a.iso", 3, DOLPHIN)
        val state = Conflict("/g/a.iso", 3, DOLPHIN, slot = 2, statePath = "StateSaves/GSHE01.s02")
        val records =
            SyncRecords(
                mapOf(key("/g/a.iso") to uploaded(5)),
                conflicts =
                    mapOf(
                        save.key to save,
                        state.key to state,
                    ),
            )
        val (needs, recent) =
            StatusRows.from(
                records,
                mapOf("/g/a.iso" to MatchResult.Matched(rom(3), MatchedBy.HASH)),
                SyncActivity(),
                emptyMap(),
                ::nameOf,
            )
        assertEquals(
            listOf(
                StatusRow("/g/a.iso", DOLPHIN, "Game 3", "Dolphin", RowKind.CONFLICT, null, null, conflict = save.key),
                StatusRow(
                    "/g/a.iso",
                    DOLPHIN,
                    "Game 3",
                    "Dolphin",
                    RowKind.CONFLICT,
                    null,
                    null,
                    slot = 2,
                    conflict = state.key,
                ),
            ),
            needs,
        )
        assertEquals(2, needs.map { it.key }.toSet().size)
        assertEquals(emptyList(), recent)
    }

    @Test
    fun pulledLastShowsDownloaded() {
        val (_, recent) =
            rows(
                mapOf(
                    key("/g/a.iso") to uploaded(5).copy(pulledAtMs = 9),
                    key("/g/b.iso") to uploaded(8).copy(pulledAtMs = 4),
                ),
            )
        assertEquals(listOf(RowKind.DOWNLOADED to 9L, RowKind.UPLOADED to 8L), recent.map { it.kind to it.atMs })
    }

    /** A 3DS game two emulators play: what one does with it says nothing of the other. */
    @Test
    fun eachEmulatorsRowTellsOfItsOwnSaves() {
        val here = GameKey("org.a", "/g/a.3ds")
        val there = GameKey("org.b", "/g/a.3ds")
        val both = mapOf(here to uploaded(5), there to uploaded(6))
        val (_, recent) =
            rows(both, activity = SyncActivity(uploading = setOf(here), waiting = mapOf(there to 9L)))
        assertEquals<Map<String?, RowKind>>(
            mapOf("org.a" to RowKind.UPLOADING, "org.b" to RowKind.WAITING),
            recent.associate { it.pkg to it.kind },
        )

        val conflict = Conflict("/g/a.3ds", 3, "org.b")
        val records = SyncRecords(both, conflicts = mapOf(conflict.key to conflict))
        val (needs, rest) = StatusRows.from(records, emptyMap(), SyncActivity(), emptyMap(), ::nameOf)
        assertEquals(listOf("org.b"), needs.map { it.emulator })
        assertEquals(listOf("org.a"), rest.map { it.pkg })
    }

    /** The emulator is off, so nothing asks which save to keep. Its save and RomM's are still not the same. */
    @Test
    fun aConflictOfAnEmulatorThatIsOffIsNotCalledSynced() {
        val off = Conflict("/g/a.iso", 3, "org.off")
        val on = Conflict("/g/b.iso", 3, DOLPHIN)
        val games = mapOf(GameKey("org.off", "/g/a.iso") to uploaded(5), key("/g/b.iso") to uploaded(4))
        val records = SyncRecords(games, conflicts = mapOf(off.key to off, on.key to on))
        val unasked = records.conflictsOutside(setOf(DOLPHIN))
        assertEquals(setOf(off.key.game), unasked)
        val asked = records.askingFor(setOf(DOLPHIN))
        val (_, others) = StatusRows.from(asked, emptyMap(), SyncActivity(unasked = unasked), emptyMap(), ::nameOf)
        assertEquals(listOf("/g/a.iso" to RowKind.LEFT_OUT), others.map { it.path to it.kind })
        val listed = StatusRows.all(others, emptyList(), listOf(GameRow("/g/a.iso", "A", "", null, pkg = null)))
        assertEquals(listOf(NotBackedUp.EMULATOR_OFF to "org.off"), listed.map { it.reason to it.emulator })
        assertEquals(RowKind.LEFT_OUT, listed.single().kind)
    }

    @Test
    fun aQuestionWithoutAKnownEmulatorNamesNone() {
        val (needs, _) = rows(emptyMap(), mapOf("/g/x.iso" to MatchResult.Several(listOf(rom(1), rom(2)))))
        assertEquals(StatusRow("/g/x.iso", null, "x", "", RowKind.WHICH_GAME, null, null, 2), needs.single())
        assertEquals("/g/x.iso", needs.single().key)
    }

    @Test
    fun gamesOfAnEmulatorWhoseSyncIsQueuedWaitToo() {
        val records =
            mapOf(
                key("/g/a.iso") to uploaded(5),
                key("/g/b.iso") to uploaded(4),
                key("/g/c.iso") to uploaded(3).copy(errors = GameErrors(save = "DAMAGED")),
                GameKey("org.other", "/g/a.iso") to uploaded(2),
            )
        val activity = SyncActivity(waiting = mapOf(key("/g/b.iso") to 9L), queued = setOf(DOLPHIN))
        val (_, recent) = rows(records, activity = activity)
        assertEquals(
            listOf(RowKind.QUEUED, RowKind.WAITING, RowKind.FAILED, RowKind.UPLOADED),
            recent.map { it.kind },
        )
    }

    private companion object {
        const val DOLPHIN = "org.dolphinemu.dolphinemu"
    }

    @Test
    fun aGameWithDifferentSavesHasOneRow() {
        val question = ShareQuestion(mapOf("org.b" to ShareChoice("1", 1), DOLPHIN to ShareChoice("2", 2)))
        val matches = mapOf("/g/a.iso" to MatchResult.Matched(rom(3), MatchedBy.HASH))
        val apart = StatusRows.apart(mapOf("/g/b.iso" to question, "/g/a.iso" to question), matches, ::nameOf)
        assertEquals(listOf("b", "Game 3"), apart.map { it.title })
        assertEquals("Dolphin + org.b", apart.first().emulator)
        assertEquals(true, apart.all { it.kind.asks && it.candidates == 2 })
        // Its rows of each emulator wait for the answer.
        val (_, synced) = rows(mapOf(key("/g/a.iso") to uploaded(5), key("/g/c.iso") to uploaded(6)))
        assertEquals(listOf("/g/c.iso"), StatusRows.all(synced, apart, emptyList()).map { it.path })
    }

    @Test
    fun aSaveAnotherEmulatorCanUseIsUsableOnceBackedUp() {
        val game = GameRow("/g/a.iso", "A", "Dolphin", null, pkg = DOLPHIN, packages = listOf(DOLPHIN), usable = true)
        val row = { one: GameRow -> StatusRows.all(emptyList(), emptyList(), listOf(one)).single().usable }
        assertEquals(listOf(true, false), listOf(row(game), row(game.copy(match = MatchResult.NotInRomm))))
        assertEquals(false, row(game.copy(usable = false)))
    }
}
