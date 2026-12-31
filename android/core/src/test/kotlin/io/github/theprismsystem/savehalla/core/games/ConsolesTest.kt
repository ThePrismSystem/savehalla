package io.github.theprismsystem.savehalla.core.games

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import kotlin.test.Test
import kotlin.test.assertEquals

class ConsolesTest {
    private fun game(
        platform: String?,
        titleId: String? = null,
    ) = LocalGame("/g/x", 1, 1, platform, titleId?.let { GameIdentity(platform!!, it, it, it, 0) }, null)

    private fun rom(
        slug: String,
        titleId: String? = null,
    ) = CatalogRom(1, "X", "x.nsp", slug, titleId, emptyList(), null, emptySet())

    @Test
    fun everyPlatformOfADefinitionHasAName() {
        val slugs = DefinitionLoader.loadAll().flatMap { it.platforms }.distinct()
        assertEquals(emptyList(), slugs.filter { Consoles.nameOf(game(it), null) == it })
    }

    @Test
    fun theNameIsTheSameForSigilsAndRommsSlug() {
        assertEquals("GameCube", Consoles.nameOf(game("gamecube"), null))
        assertEquals("GameCube", Consoles.nameOf(null, rom("ngc")))
        assertEquals("snes", Consoles.nameOf(null, rom("snes")))
        assertEquals("", Consoles.nameOf(game(null), null))
        assertEquals("", Consoles.nameOf(null, null))
    }

    @Test
    fun aSwitch2GameIsNotUnderTheSwitch() {
        assertEquals("Nintendo Switch", Consoles.nameOf(game("switch", "0100000000010000"), null))
        assertEquals("Nintendo Switch 2", Consoles.nameOf(game("switch", "0400000000010000"), null))
        assertEquals("Nintendo Switch 2", Consoles.nameOf(game("switch"), rom("switch-2")))
        assertEquals("Nintendo Switch 2", Consoles.nameOf(null, rom("switch", "0400000000010000")))
        // The ID of another console's game can start the same.
        assertEquals("Nintendo 3DS", Consoles.nameOf(game("3ds", "0400000000010000"), null))
    }

    @Test
    fun consolesAreInTheOrderOfTheirCompanyAndAge() {
        val names = listOf("Wii", "", "snes", "Dreamcast", "GameCube", "Amiga", "Nintendo Switch 2", "Xbox")
        assertEquals(
            listOf("Xbox", "GameCube", "Wii", "Nintendo Switch 2", "Dreamcast", "Amiga", "snes", ""),
            names.sortedWith(Consoles.ORDER),
        )
        assertEquals("Nintendo", Consoles.companyOf("Nintendo Switch 2"))
        assertEquals("", Consoles.companyOf("snes"))
    }
}
