package io.github.theprismsystem.savehalla.core.games

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import kotlin.test.Test
import kotlin.test.assertEquals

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
        val rows = GameList.rows(index, matches, GameFilter.ALL, emulators, noCore = setOf("/p/crisis.cso"))
        assertEquals(listOf("/p/crisis.cso"), rows.filter { it.noCore }.map { it.path })
    }
}
