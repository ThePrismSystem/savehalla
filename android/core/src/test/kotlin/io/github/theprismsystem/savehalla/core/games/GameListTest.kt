package io.github.theprismsystem.savehalla.core.games

import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.upload.UploadFailure
import io.github.theprismsystem.savehalla.core.upload.UploadNote
import io.github.theprismsystem.savehalla.core.upload.UploadRecord
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class GameListTest {
    private fun rom(
        id: Int,
        name: String?,
    ) = CatalogRom(id, name, "file$id.iso", "ngc", null, emptyList(), null, emptySet())

    private fun game(
        path: String,
        platform: String,
    ) = LocalGame(path, 1, 1, platform, null, null)

    private val index =
        LibraryIndex(
            listOf(
                game("/g/zelda.iso", "gamecube"),
                game("/g/xd.iso", "gamecube"),
                game("/p/crisis.cso", "psp"),
                game("/g/homebrew.dol", "gamecube"),
                game("/g/unscanned.iso", "gamecube"),
            ),
        )
    private val matches =
        mapOf(
            "/g/zelda.iso" to MatchResult.Matched(rom(1, "The Wind Waker"), MatchedBy.HASH),
            "/g/xd.iso" to MatchResult.Several(listOf(rom(2, "XD"), rom(3, "XD hack"))),
            "/p/crisis.cso" to MatchResult.Matched(rom(4, null), MatchedBy.ID),
            "/g/homebrew.dol" to MatchResult.NotInRomm,
        )
    private val emulators = mapOf("gamecube" to "Dolphin", "psp" to "PPSSPP")

    private fun rows(filter: GameFilter) = GameList.rows(index, matches, filter, emulators)

    @Test
    fun filtersNeedsAnswer() = assertEquals(listOf("/g/xd.iso"), rows(GameFilter.NEEDS_ANSWER).map { it.path })

    @Test
    fun filtersNotInRomm() = assertEquals(listOf("/g/homebrew.dol"), rows(GameFilter.NOT_IN_ROMM).map { it.path })

    @Test
    fun groupsByEmulator() {
        val all = rows(GameFilter.ALL)
        assertEquals(listOf("Dolphin", "Dolphin", "Dolphin", "Dolphin", "PPSSPP"), all.map { it.group })
        assertEquals(GameRow("/p/crisis.cso", "file4.iso", "PPSSPP", matches["/p/crisis.cso"]), all.last())
    }

    @Test
    fun sortsByName() =
        assertEquals(
            listOf("homebrew", "The Wind Waker", "unscanned", "xd"),
            rows(GameFilter.ALL).filter { it.group == "Dolphin" }.map { it.title },
        )

    @Test
    fun emulatorNamesPreferWatchedOnes() {
        val definitions = DefinitionLoader.loadAll()
        assertEquals("ARMSX1", GameList.emulatorNames(definitions, emptySet())["psx"])
        assertEquals("DuckStation", GameList.emulatorNames(definitions, setOf("com.github.stenzek.duckstation"))["psx"])
        assertEquals("Dolphin", GameList.emulatorNames(definitions, emptySet())["wii"])
    }

    @Test
    fun switchTwoGroupsWithSwitch() {
        // Banana Native plays switch-2 and is the only one watched; its games read as switch.
        val names = GameList.emulatorNames(DefinitionLoader.loadAll(), setOf("dev.bananative.android"))
        val rows = GameList.rows(LibraryIndex(listOf(game("/s/game.nsp", "switch"))), emptyMap(), GameFilter.ALL, names)
        assertEquals("Banana Native", rows.single().group)
    }

    @Test
    fun platformWithoutAnEmulatorGroupsUnderItsName() {
        val rows =
            GameList.rows(
                LibraryIndex(listOf(game("/n/mario.z64", "n64"))),
                emptyMap(),
                GameFilter.ALL,
                emulators,
            )
        assertEquals(GameRow("/n/mario.z64", "mario", "n64", null), rows.single())
    }

    @Test
    fun gameWithoutACoreIsMarked() {
        val rows = GameList.rows(index, matches, GameFilter.ALL, emulators, RowNotes(noCore = setOf("/p/crisis.cso")))
        assertEquals(listOf("/p/crisis.cso"), rows.filter { it.noCore }.map { it.path })
    }

    @Test
    fun gameRommLacksSaysWhereItsUploadStands() {
        val uploads =
            UploadRecords(
                games = mapOf("/g/homebrew.dol" to UploadRecord(1, 1, 3, "homebrew.dol", waitingForScan = true)),
                noPlatform = mapOf("/g/unscanned.iso" to "gamecube"),
            )
        val rows =
            GameList.rows(
                index,
                matches + ("/g/unscanned.iso" to MatchResult.NotInRomm),
                GameFilter.ALL,
                emulators,
                RowNotes(uploads = uploads),
            )
        assertEquals(
            mapOf(
                "/g/homebrew.dol" to UploadNote.WaitingForScan,
                "/g/unscanned.iso" to UploadNote.NoPlatform("gamecube"),
            ),
            rows.filter { it.upload != null }.associate { it.path to it.upload },
        )
    }

    @Test
    fun uploadedGameRommNowHasNeedsNoNote() {
        val uploads =
            UploadRecords(
                games =
                    mapOf(
                        "/g/zelda.iso" to UploadRecord(1, 1, 3, "zelda.iso", waitingForScan = true),
                    ),
            )
        val rows = GameList.rows(index, matches, GameFilter.ALL, emulators, RowNotes(uploads = uploads))
        assertEquals(emptyList(), rows.filter { it.upload != null })
    }

    @Test
    fun aReasonPlayingWontFixStandsInForTheMissingCore() {
        val path = "/p/crisis.cso"
        val notes = RowNotes(noCore = setOf(path), leftOut = mapOf(path to LeftOut.NO_CORE_INFO))
        val row = GameList.rows(index, matches, GameFilter.ALL, emulators, notes).single { it.path == path }
        assertEquals(LeftOut.NO_CORE_INFO, row.leftOut)
        assertFalse(row.noCore)
    }

    @Test
    fun aFailedUploadIsNotedEvenOnceRommHasTheGame() {
        val path = "/p/crisis.cso"
        val uploads = UploadRecords(failed = mapOf(path to UploadFailure("RomM answered 413", "x.bin", 1, 1, false)))
        val rom = CatalogRom(1, "Crisis", "crisis.cso", "psp", null, emptyList(), null, emptySet())
        val inRomm = mapOf(path to MatchResult.Matched(rom, MatchedBy.ID))
        val rows = GameList.rows(index, inRomm, GameFilter.ALL, emulators, RowNotes(uploads = uploads))
        val row = rows.single { it.path == path }
        assertEquals(UploadNote.Failed("RomM answered 413", again = false), row.upload)
    }
}
