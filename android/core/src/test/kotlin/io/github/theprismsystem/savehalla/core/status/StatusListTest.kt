package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.CardClaim
import io.github.theprismsystem.savehalla.core.backup.CardSave
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.games.Consoles
import io.github.theprismsystem.savehalla.core.games.GameRow
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.retroarch.CoreChoice
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.upload.UploadNote
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatusListTest {
    private fun row(
        title: String,
        console: String = "GameCube",
        kind: RowKind = RowKind.UPLOADED,
        atMs: Long? = 5,
        pkg: String = "org.a",
    ) = StatusRow("/g/$title", pkg, title, pkg, kind, atMs, null, console = console)

    private fun game(
        title: String,
        match: MatchResult? = null,
        packages: List<String> = listOf("org.a"),
        leftOut: LeftOut? = null,
        noCore: Boolean = false,
    ) = GameRow(
        "/g/$title",
        title,
        packages.joinToString(" + "),
        match,
        noCore,
        leftOut,
        pkg = packages.firstOrNull(),
        packages = packages,
        console = "GameCube",
        titleId = "ID",
    )

    private val rom = CatalogRom(1, "Pikmin", "p.iso", "ngc", null, emptyList(), null, emptySet())

    @Test
    fun aGameThatCantBeBackedUpSaysWhy() {
        val reasons =
            listOf(
                game("a", leftOut = LeftOut.NO_ID),
                game("b", leftOut = LeftOut.HISTORY_UNREADABLE),
                game("c", leftOut = LeftOut.NO_CORE_INFO),
                game("d", leftOut = LeftOut.SHARED_FOLDER),
                game("e", leftOut = LeftOut.NO_CORE_FOLDER),
                game("f", leftOut = LeftOut.NEWER_IN_APP),
                game("g", leftOut = LeftOut.OTHER_FORMAT),
                game("h", leftOut = LeftOut.NO_CARD),
                game("i", leftOut = LeftOut.ARCHIVE),
                game("i2", leftOut = LeftOut.SHARED_NAME),
                game("j", noCore = true),
                game("k", MatchResult.NotInRomm),
            )
        val rows = StatusRows.all(emptyList(), emptyList(), reasons)
        // A save the player gave no game has a row of its own, and so has one of an emulator that is off.
        assertEquals(NotBackedUp.entries - NotBackedUp.CARD_SAVE - NotBackedUp.EMULATOR_OFF, rows.map { it.reason })
        assertTrue(rows.all { it.kind.notBackedUp })
        assertEquals(listOf(RowKind.LEFT_OUT, RowKind.NOT_IN_ROMM), rows.takeLast(2).map { it.kind })
    }

    @Test
    fun aSyncedGameKeepsItsStateAndLearnsTheRest() {
        val note = UploadNote.WaitingForScan
        val known = game("Pikmin", MatchResult.Matched(rom, MatchedBy.HASH)).copy(upload = note)
        val row = StatusRows.all(listOf(row("Pikmin")), emptyList(), listOf(known)).single()
        assertEquals(RowKind.UPLOADED, row.kind)
        assertEquals(MatchedBy.HASH, row.matchedBy)
        assertEquals("ID", row.titleId)
        assertEquals(note, row.upload)
        assertNull(row.reason)
    }

    @Test
    fun emulatorsWithOneSaveShareARowThatNeedsTheMostAttention() {
        val synced =
            listOf(row("Hades", atMs = 9, pkg = "org.a"), row("Hades", kind = RowKind.FAILED, atMs = 3, pkg = "org.b"))
        val both = listOf(game("Hades", packages = listOf("org.a", "org.b")))
        val failed = StatusRows.all(synced, emptyList(), both).single()
        assertEquals(RowKind.FAILED to "org.a + org.b", failed.kind to failed.emulator)
        val fine = StatusRows.all(listOf(synced[0], synced[1].copy(kind = RowKind.UPLOADED)), emptyList(), both)
        assertEquals("org.a", fine.single().pkg)
        // Two saves are two rows.
        val apart = listOf(game("Hades"), game("Hades", packages = listOf("org.b")))
        assertEquals(listOf("org.a", "org.b"), StatusRows.all(synced, emptyList(), apart).map { it.pkg })
    }

    @Test
    fun aGameThatSyncedBeforeCanBeLeftOutSince() {
        val since =
            listOf(game("Quest", MatchResult.Matched(rom, MatchedBy.HASH), leftOut = LeftOut.HISTORY_UNREADABLE))
        val row = StatusRows.all(listOf(row("Quest")), emptyList(), since).single()
        assertEquals(RowKind.LEFT_OUT to NotBackedUp.HISTORY_UNREADABLE, row.kind to row.reason)
        val failed = StatusRows.all(listOf(row("Quest", kind = RowKind.FAILED)), emptyList(), since).single()
        assertEquals(RowKind.FAILED to null, failed.kind to failed.reason)
        val inRomm = StatusRows.all(listOf(row("Quest")), emptyList(), listOf(game("Quest", MatchResult.NotInRomm)))
        assertEquals(RowKind.UPLOADED, inRomm.single().kind)
    }

    @Test
    fun aGameOfAnEmulatorThatIsOffShowsOnce() {
        val off = listOf(game("Hades", MatchResult.Matched(rom, MatchedBy.ID), packages = emptyList()))
        val shown = StatusRows.all(listOf(row("Hades"), row("Hades", pkg = "org.b")), emptyList(), off)
        assertEquals(listOf("org.a", "org.b"), shown.map { it.emulator })
        assertTrue(shown.all { it.kind == RowKind.UPLOADED && it.matchedBy == MatchedBy.ID })
    }

    @Test
    fun aGameWithTwoSavesCountsOnce() {
        val rows = listOf("org.a", "org.b").map { row("Hades", kind = RowKind.NOT_IN_ROMM, pkg = it) }
        assertEquals(1 to 1, GroupState.of(rows).let { it.games to it.notBackedUp })
        assertEquals(RowKind.NOT_IN_ROMM, GroupState.of(rows).kind)
    }

    @Test
    fun aDownloadedSaveIsAsGoodAsAnUploadedOne() {
        val synced = listOf(row("Hades", atMs = 3), row("Hades", kind = RowKind.DOWNLOADED, atMs = 9, pkg = "org.b"))
        val both = listOf(game("Hades", packages = listOf("org.a", "org.b")))
        assertEquals("org.b", StatusRows.all(synced, emptyList(), both).single().pkg)
    }

    @Test
    fun aGameThatRommLostIsNotBackedUpAnyMore() {
        val lost = row("Pikmin", kind = RowKind.NOT_IN_ROMM)
        val row = StatusRows.all(listOf(lost), emptyList(), listOf(game("Pikmin", MatchResult.NotInRomm))).single()
        assertEquals(NotBackedUp.NOT_IN_ROMM, row.reason)
        val known = game("Pikmin", MatchResult.Matched(rom.copy(titleId = "GPIE01"), MatchedBy.ID))
        assertEquals("GPIE01", StatusRows.all(emptyList(), emptyList(), listOf(known)).single().titleId)
    }

    @Test
    fun aGameThatAsksIsOnlyAmongTheQuestions() {
        val which = row("a", kind = RowKind.WHICH_GAME)
        val conflict = row("b", kind = RowKind.CONFLICT)
        val games =
            listOf(game("a", MatchResult.Several(listOf(rom, rom))), game("b"), game("b", packages = listOf("org.b")))
        assertEquals(listOf("org.b"), StatusRows.all(emptyList(), listOf(which, conflict), games).map { it.pkg })
    }

    @Test
    fun aGameWithoutARecordWaitsAndOneWithoutAFileStays() {
        val rows =
            StatusRows.all(
                listOf(row("Gone")),
                emptyList(),
                listOf(game("apple", MatchResult.Matched(rom, MatchedBy.ID))),
            )
        assertEquals(listOf("apple" to RowKind.QUEUED, "Gone" to RowKind.UPLOADED), rows.map { it.title to it.kind })
    }

    private val asks = listOf(row("Pokemon XG", kind = RowKind.WHICH_GAME))
    private val games =
        listOf(
            row("Okami", "PlayStation 2", atMs = 7),
            row("Hades", "Nintendo Switch", RowKind.FAILED, atMs = 1),
            row("Celeste", "Nintendo Switch", atMs = 4),
            row("Rayman", "PS Vita", RowKind.FAILED, atMs = 1),
            row("Pikmin", atMs = 9),
            row("Homebrew", kind = RowKind.NOT_IN_ROMM, atMs = 8),
            row("Ikaruga", kind = RowKind.QUEUED, atMs = null),
            row("Halo", "Xbox", RowKind.UPLOADING, atMs = null),
            row("Mystery", "", atMs = 2),
            row("Odd", "Amiga", atMs = 3),
        )

    private fun shown(
        filter: StatusFilter = StatusFilter.ALL,
        query: String = "",
    ) = StatusList.of(asks, games, filter, query)

    @Test
    fun consolesAreByCompanyThenAge() {
        val consoles = shown().consoles
        assertEquals(
            listOf("Xbox", "GameCube", "Nintendo Switch", "PlayStation 2", "Amiga", ""),
            consoles.map { it.name },
        )
        assertEquals(listOf("Microsoft", "Nintendo", null, "Sony", "", null), consoles.map { it.heading })
        assertFalse(shown().opensAll)
    }

    @Test
    fun questionsAndFailedSavesAreAboveTheConsolesThatCountThem() {
        assertEquals(asks, shown().asking)
        assertEquals(listOf("Hades", "Rayman"), shown().failed.map { it.title })
        val byName = shown().consoles.associateBy { it.name }
        assertEquals(listOf("Celeste"), byName.getValue("Nintendo Switch").rows.map { it.title })
        assertEquals(RowKind.FAILED, byName.getValue("Nintendo Switch").state.kind)
        assertEquals(4 to 1, byName.getValue("GameCube").state.let { it.games to it.asking })
    }

    @Test
    fun theRecentOnesAreNewestFirstWithWhatUploadsNowBeforeThem() {
        val recent = shown(StatusFilter.RECENT)
        assertEquals(listOf("Halo", "Pikmin", "Okami", "Celeste", "Odd", "Mystery"), recent.recent.map { it.title })
        assertEquals(emptyList(), recent.consoles)
        val many = StatusList.of(emptyList(), (1..30).map { row("$it", atMs = it.toLong()) }, StatusFilter.RECENT, "")
        assertEquals((30 downTo 11).map { "$it" }, many.recent.map { it.title })
    }

    @Test
    fun aFilterShowsJustItsGames() {
        val asked = shown(StatusFilter.NEEDS_ANSWER)
        assertEquals(asks, asked.asking)
        assertEquals(emptyList(), asked.failed + asked.recent + asked.consoles.flatMap { it.rows })
        val left = shown(StatusFilter.NOT_BACKED_UP)
        assertEquals(
            listOf("Homebrew"),
            left.consoles
                .single()
                .rows
                .map { it.title },
        )
        assertEquals(
            1,
            left.consoles
                .single()
                .state.games,
        )
        assertEquals(emptyList(), left.asking + left.failed)
        assertTrue(left.opensAll)
        assertTrue(shown(StatusFilter.NOT_BACKED_UP, "zelda").isEmpty)
        assertFalse(left.isEmpty)
    }

    @Test
    fun aSearchLooksInAllGamesAndOpensTheirConsoles() {
        val found = shown(query = " ha ")
        assertEquals(
            listOf("Halo"),
            found.consoles
                .single()
                .rows
                .map { it.title },
        )
        assertEquals(listOf("Hades"), found.failed.map { it.title })
        assertTrue(found.opensAll)
        assertEquals(asks, shown(query = "pokemon").asking)
        assertTrue(shown(query = "zelda").isEmpty)
    }

    @Test
    fun theFirstGameShownNeedsThePlayerOrSyncedLast() {
        assertEquals("Pokemon XG", StatusList.firstChoice(asks, games)?.title)
        assertEquals("Hades", StatusList.firstChoice(emptyList(), games)?.title)
        val synced = games.filter { it.kind == RowKind.UPLOADED || it.kind.notBackedUp }
        assertEquals("Pikmin", StatusList.firstChoice(emptyList(), synced)?.title)
        assertNull(StatusList.firstChoice(emptyList(), emptyList()))
    }

    @Test
    fun theChosenGameStaysChosenWhenItsEmulatorsGetOneRow() {
        val chosen = row("Kirby", pkg = "org.b")
        val merged = row("Kirby", atMs = 1).copy(sharesSave = true)
        val others = listOf(row("Pikmin", atMs = 9))
        assertEquals(chosen, StatusList.focused(chosen.key, emptyList(), others + chosen))
        assertEquals(merged, StatusList.focused(chosen.key, emptyList(), others + merged))
        assertEquals("Pikmin", StatusList.focused(chosen.key, emptyList(), others + row("Kirby", atMs = 1))?.title)
        assertEquals("Pikmin", StatusList.focused(null, emptyList(), others + merged)?.title)
    }

    @Test
    fun theOnlyConsoleIsOpen() {
        assertTrue(StatusList.of(emptyList(), games.take(1), StatusFilter.ALL, "").opensAll)
    }

    @Test
    fun rowsKnowTheirPlaceInTheList() {
        assertEquals(listOf("Pokemon XG", "Hades", "Rayman", "Halo"), shown().rows.take(4).map { it.title })
    }

    @Test
    fun aSaveOnlyRommHasDoesNotWait() {
        val matched = MatchResult.Matched(rom, MatchedBy.HASH)
        val away = game("Pikmin", matched).copy(onlyInRomm = true, stopped = "Gone")
        val row = StatusRows.all(emptyList(), emptyList(), listOf(away)).single()
        assertEquals(RowKind.ONLY_IN_ROMM, row.kind)
        assertFalse(row.kind.notBackedUp)
        assertNull(row.problem)
        val here = StatusRows.all(emptyList(), emptyList(), listOf(away.copy(onlyInRomm = false))).single()
        assertEquals(RowKind.QUEUED to "Gone", here.kind to here.problem)
    }

    /** The emulator that has the question, while another one syncs the same game. */
    @Test
    fun aCoreQuestionStandsInForItsEmulatorsRow() {
        val key = GameKey("ra", "/g/Quest")
        val choices = listOf(CoreChoice("mgba", "mGBA"), CoreChoice("gpsp", "gpSP"))
        val records = SyncRecords(noCore = setOf(key), coreQuestions = mapOf(key to choices))
        val needs = StatusRows.from(records, emptyMap(), SyncActivity(), emptyMap()) { it }.first
        assertEquals(RowKind.WHICH_CORE to 2, needs.single().let { it.kind to it.candidates })
        assertTrue(needs.single().kind.asks)
        // Which game it is comes first.
        val several = mapOf(key.path to MatchResult.Several(listOf(rom, rom)))
        val asked = StatusRows.from(records, several, SyncActivity(), emptyMap()) { it }.first
        assertEquals(listOf(RowKind.WHICH_GAME), asked.map { it.kind })
    }

    @Test
    fun aSaveOnASharedCardAsksWhichGameItIsFrom() {
        val save = CardSave("ra", "gpgx", "segacd", "LUNAR______")
        val key = GameKey("ra", "/g/Lunar.chd")
        val waiting = GameKey("ra", "/g/Quest.gba")
        val records =
            SyncRecords(
                mapOf(key to GameRecord(1), waiting to GameRecord(2)),
                unclaimed = listOf(save),
                cardClaims =
                    listOf(
                        CardClaim(save.copy(name = "OTHER"), key.path),
                        CardClaim(save.copy(name = "NONE"), null),
                    ),
                noCore = setOf(waiting),
                coreQuestions = mapOf(waiting to listOf(CoreChoice("mgba", "mGBA"))),
            )
        val (needs, synced) = StatusRows.from(records, emptyMap(), SyncActivity(), emptyMap()) { it }
        assertEquals(
            listOf("LUNAR" to RowKind.WHICH_SAVE, "Quest" to RowKind.WHICH_CORE),
            needs.map {
                it.title to
                    it.kind
            },
        )
        assertEquals(listOf(save), needs.first().cardSaves)
        // Quest synced before, but its question stands in for that row. Lunar can give its save to another game.
        val (idle, own) = synced.partition { it.reason == NotBackedUp.CARD_SAVE }
        assertEquals(listOf(key.path to listOf("OTHER")), own.map { it.path to it.cardSaves.map(CardSave::name) })
        // The player can still change their mind about this one.
        assertEquals(listOf("NONE" to RowKind.LEFT_OUT), idle.map { it.title to it.kind })
    }

    @Test
    fun aRowNamesTheSystemOfItsGameOrCard() {
        val games =
            listOf(LocalGame("/a.gba", 1, 1, "gba", null, null), LocalGame("/b.chd", 1, 1, "segacd", null, null))
        val asked = SyncRecords(unclaimed = listOf(CardSave("ra", "gpgx", "segacd", "LUNAR")))
        val card = StatusRows.from(asked, emptyMap(), SyncActivity(), emptyMap()) { it }.first.single()
        assertEquals(Consoles.nameOf(games.last(), null), card.consoleIn(games, null))
        assertEquals(
            Consoles.nameOf(games.first(), null),
            card.copy(path = "/a.gba", kind = RowKind.QUEUED).consoleIn(games, null),
        )
    }
}
