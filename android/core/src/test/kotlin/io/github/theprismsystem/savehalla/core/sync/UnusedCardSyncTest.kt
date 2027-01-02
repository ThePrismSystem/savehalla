package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** EmuCoreX with empty card slots, and the card that 0.1.0-beta.1 made for a download. */
class UnusedCardSyncTest : ShippedSyncFixture() {
    private val emuCoreX = "com.sbro.emucorex"

    private fun noteWith(card: String): String {
        game("Odin.iso", GameIdentity("ps2", "SLUS-21577", "SLUS-21577", "SLUS-21577", 0))
        put("${data(emuCoreX)}/memcards/$card")
        cards["memcards/$card"] = listOf("SLUS-21577")
        return assertIs<SyncResult.Ran>(run(emuCoreX)).fallback.orEmpty()
    }

    @Test
    fun theCardThatNoSlotUsesIsToldOf() {
        val note = noteWith("no card in use.ps2")
        assertTrue("Select that card in EmuCoreX" in note, note)
    }

    @Test
    fun anotherCardIsNot() = assertEquals("", noteWith("Mcd001.ps2"))
}
