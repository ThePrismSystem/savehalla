package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.recordKey
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.sync.Conflict
import kotlin.test.Test
import kotlin.test.assertEquals

class StatusRowsTest {
    private fun rom(id: Int) = CatalogRom(id, "Game $id", "game$id.iso", "ngc", null, emptyList(), null, emptySet())

    private fun uploaded(
        at: Long,
        romId: Int = 1,
    ) = GameRecord(romId, pkg = "org.dolphinemu.dolphinemu", uploadedAtMs = at)

    private val emulators = mapOf("/g/needs.iso" to "Dolphin", "/g/a.iso" to "Dolphin")

    private fun rows(
        records: Map<String, GameRecord>,
        matches: Map<String, MatchResult> = emptyMap(),
        activity: SyncActivity = SyncActivity(),
    ) = StatusRows.from(SyncRecords(records), matches, activity, emulators)

    @Test
    fun needsAnswerFirst() {
        val (needs, recent) =
            rows(
                mapOf("/g/a.iso" to uploaded(5)),
                mapOf(
                    "/g/needs.iso" to MatchResult.Several(listOf(rom(1), rom(2))),
                    "/g/a.iso" to MatchResult.Matched(rom(3), MatchedBy.HASH),
                ),
            )
        assertEquals(listOf(StatusRow("/g/needs.iso", "needs", "Dolphin", RowKind.WHICH_GAME, null, null, 2)), needs)
        val row = StatusRow("/g/a.iso", "Game 3", "Dolphin", RowKind.UPLOADED, 5, null, id = "/g/a.iso")
        assertEquals(listOf(row), recent)
    }

    @Test
    fun recentNewestFirstCappedAt20() {
        val records = (1..25).associate { "/g/$it.iso" to uploaded(it.toLong()) }
        val (_, recent) = rows(records)
        assertEquals(20, recent.size)
        assertEquals((25 downTo 6).map { "/g/$it.iso" }, recent.map { it.path })
        assertEquals("25", recent.first().title)
    }

    @Test
    fun oneGameInTwoEmulatorsGetsTwoRows() {
        val azahar = GameRecord(1, pkg = "io.github.lime3ds.android", uploadedAtMs = 5)
        val (_, recent) =
            rows(
                mapOf(
                    recordKey("io.github.lime3ds.android", "/g/a.3ds") to azahar,
                    recordKey("io.github.azahar_rf", "/g/a.3ds") to azahar.copy(pkg = "io.github.azahar_rf"),
                ),
            )
        assertEquals(listOf("/g/a.3ds", "/g/a.3ds"), recent.map { it.path })
        assertEquals(2, recent.map { it.key }.toSet().size)
    }

    @Test
    fun failedRowsAreAlwaysListed() {
        val records =
            (1..25).associate { "/g/$it.iso" to uploaded(it.toLong()) } +
                ("/g/1.iso" to uploaded(1).copy(lastError = "RomM answered 400"))
        val (_, recent) = rows(records)
        assertEquals(20, recent.size)
        assertEquals(RowKind.FAILED, recent.single { it.path == "/g/1.iso" }.kind)
    }

    @Test
    fun waitingWhenRetryPending() {
        val (_, recent) =
            rows(
                mapOf("/g/a.iso" to uploaded(5)),
                activity =
                    SyncActivity(
                        waiting =
                            mapOf(
                                "/g/a.iso" to 900L,
                            ),
                    ),
            )
        assertEquals(RowKind.WAITING, recent.single().kind)
        assertEquals(900L, recent.single().retryAtMs)
    }

    @Test
    fun failedCarriesRetryTime() {
        val failed = mapOf("/g/a.iso" to uploaded(5).copy(lastError = "RomM answered 400"))
        assertEquals(700L, rows(failed, activity = SyncActivity(nextCheckMs = 700L)).second.single().retryAtMs)
        val (_, waiting) =
            rows(
                failed,
                activity = SyncActivity(waiting = mapOf("/g/a.iso" to 300L), nextCheckMs = 700L),
            )
        assertEquals(RowKind.WAITING, waiting.single().kind)
        val (_, plain) = rows(failed)
        assertEquals(StatusRow("/g/a.iso", "a", "Dolphin", RowKind.FAILED, 5, null, id = "/g/a.iso"), plain.single())
    }

    @Test
    fun uploadingWhileRunning() {
        val (_, recent) =
            rows(
                mapOf("/g/a.iso" to uploaded(5), "/g/b.iso" to uploaded(9)),
                activity = SyncActivity(uploading = setOf("/g/a.iso", "/g/new.iso")),
            )
        assertEquals(
            listOf("/g/a.iso" to RowKind.UPLOADING, "/g/new.iso" to RowKind.UPLOADING, "/g/b.iso" to RowKind.UPLOADED),
            recent.map { it.path to it.kind },
        )
        assertEquals("", recent[1].emulator)
    }

    @Test
    fun notInRommWhenNoLongerMatched() {
        val (_, recent) = rows(mapOf("/g/a.iso" to uploaded(5)), mapOf("/g/a.iso" to MatchResult.NotInRomm))
        assertEquals(RowKind.NOT_IN_ROMM, recent.single().kind)
    }

    @Test
    fun matchesNameRecordedGamesAndWaitingAnswers() {
        val twins = listOf(rom(1).copy(titleId = "GSHE01"), rom(2).copy(titleId = "GSHE01"))
        val catalog = RommCatalog(twins + rom(3))
        val waiting =
            LocalGame("/g/needs.iso", 1, 1, "gamecube", GameIdentity("gamecube", "GSHE01", "GSHE", "GSHE01", 0), null)
        val records = SyncRecords(mapOf("/g/a.iso" to uploaded(5, romId = 3), "/g/gone.iso" to uploaded(6, romId = 9)))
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
                mapOf("/g/needs.iso" to uploaded(5)),
                mapOf(
                    "/g/needs.iso" to MatchResult.Several(listOf(rom(1), rom(2))),
                ),
            )
        assertEquals(1, needs.size)
        assertEquals(emptyList(), recent)
    }

    @Test
    fun conflictsNeedAnAnswerAndLeaveRecent() {
        val save = Conflict("/g/a.iso", 3, "org.dolphinemu.dolphinemu")
        val state = Conflict("/g/a.iso", 3, "org.dolphinemu.dolphinemu", slot = 2)
        val records =
            SyncRecords(
                mapOf("/g/a.iso" to uploaded(5)),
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
                emulators,
            )
        assertEquals(
            listOf(
                StatusRow("/g/a.iso", "Game 3", "Dolphin", RowKind.CONFLICT, null, null, id = save.key),
                StatusRow(
                    "/g/a.iso",
                    "Game 3",
                    "Dolphin",
                    RowKind.CONFLICT,
                    null,
                    null,
                    slot = 2,
                    id = state.key,
                ),
            ),
            needs,
        )
        assertEquals("org.dolphinemu.dolphinemu:/g/a.iso#2", needs[1].key)
        assertEquals(emptyList(), recent)
    }

    @Test
    fun pulledLastShowsDownloaded() {
        val (_, recent) =
            rows(
                mapOf(
                    "/g/a.iso" to uploaded(5).copy(pulledAtMs = 9),
                    "/g/b.iso" to uploaded(8).copy(pulledAtMs = 4),
                ),
            )
        assertEquals(listOf(RowKind.DOWNLOADED to 9L, RowKind.UPLOADED to 8L), recent.map { it.kind to it.atMs })
    }
}
