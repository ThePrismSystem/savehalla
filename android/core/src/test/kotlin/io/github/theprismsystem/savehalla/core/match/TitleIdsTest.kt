package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TitleIdsTest {
    private fun read(
        serial: String,
        platform: String = "switch",
        addOn: Boolean = false,
    ) = GameIdentity(platform, "0100152000022000", "0100152000022000", serial, 0, addOn)

    /** What sigil gives without the Switch keys: the serial, and no word on what the file is. */
    @Test
    fun theSerialTellsAnUpdateOrDlcFromItsGame() {
        assertFalse(read("0100152000022000").isAddOn)
        assertTrue(read("0100152000022800").isAddOn)
        assertTrue(read("0100152000023001").isAddOn)
        assertTrue(read("0100152000023000").isAddOn)
        // One of several programs of a game.
        assertFalse(read("0400FF500E34A001").isAddOn)
        assertFalse(read("0100152000022800", platform = "3ds").isAddOn)
        assertFalse(read("GSHE01").isAddOn)
        assertFalse(read("1800").isAddOn)
        assertFalse(read("not a hex number").isAddOn)
        assertTrue(read("0100152000022000", addOn = true).isAddOn)
    }

    private fun rom(
        fsName: String,
        platform: String = "switch",
    ) = CatalogRom(1, fsName, fsName, platform, null, emptyList(), null, emptySet())

    @Test
    fun aNameTellsAnUpdateOrDlcToo() {
        assertTrue(TitleIds.isAddOn(rom("Kart [0100152000022800][v1507328].nsp")))
        assertTrue(TitleIds.isAddOn(rom("Kart [DLC][010015200002300x][v1114112].nsp")))
        assertFalse(TitleIds.isAddOn(rom("Kart [0100152000022000][v0].nsp")))
        assertFalse(TitleIds.isAddOn(rom("Kart [0400FF500E34A001][v0].nup")))
        assertFalse(TitleIds.isAddOn(rom("Kart.nsp")))
        assertFalse(TitleIds.isAddOn(rom("Kart [0004000000033800].3ds", "3ds")))
        assertEquals(null, TitleIds.inName("switch", "Kart [0100152000022800].nsp"))
        assertEquals("0100152000022000", TitleIds.inName("switch", "Kart [0100152000022000].nsp"))
    }

    @Test
    fun anUpdateOrDlcNamesItsGame() {
        assertEquals("0100152000022000", TitleIds.gameOfAddOn(rom("Kart [0100152000022800][v1].nsp")))
        assertEquals("0100152000022000", TitleIds.gameOfAddOn(rom("Kart [DLC][010015200002300x].nsp")))
        assertEquals(null, TitleIds.gameOfAddOn(rom("Kart [0100152000022000].nsp")))
        assertEquals(null, TitleIds.gameOfAddOn(rom("Kart.nsp")))
    }

    /** A file with the game and its update names both. */
    @Test
    fun aGameIdInTheNameWins() {
        for (name in listOf(
            "Kart [0100152000022000][0100152000022800].nsp",
            "Kart [0100152000022800][0100152000022000].nsp",
        )) {
            assertFalse(TitleIds.isAddOn(rom(name)))
            assertEquals("0100152000022000", TitleIds.of(rom(name)))
        }
    }
}
