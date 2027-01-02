package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SaveFamiliesTest {
    /** hakuX and X1 BOX sign saves with keys of their own, so a game can call the save of the other damaged. */
    @Test
    fun xboxEmulatorsHaveSavesOfTheirOwn() {
        assertEquals(setOf("x1box"), SaveFamilies.layoutsWith("x1box", "xbox"))
        assertEquals(setOf("hakux"), SaveFamilies.layoutsWith("hakux", "xbox"))
    }

    @Test
    fun eachFamilyIsForItsConsole() {
        assertTrue("armsx1" in SaveFamilies.layoutsWith("duckstation", "psx"))
        assertTrue("armsx1" in SaveFamilies.layoutsWith("duckstation", "ps"))
        assertTrue("mupen64plus_standalone" in SaveFamilies.layoutsWith("mupen64plus_next", "n64"))
        assertEquals(setOf("ppsspp"), SaveFamilies.layoutsWith("ppsspp", "psx"))
    }

    @Test
    fun aLayoutIsAlwaysInItsOwnFamily() =
        assertEquals(setOf("dolphin_standalone"), SaveFamilies.layoutsWith("dolphin_standalone", "gamecube"))

    @Test
    fun onlyAGameKeptTheSameTakesTheSavesOfOtherLayouts() {
        val settings = Settings(sameSaves = SameSaves().with("/a", true))
        assertEquals(setOf("eden", "citron", "lemon", "peanuts"), settings.layoutsOf("/a", "switch", "eden"))
        assertEquals(setOf("eden"), settings.layoutsOf("/b", "switch", "eden"))
        assertEquals(setOf("eden"), settings.layoutsOf("/a", null, "eden"))
    }

    @Test
    fun aGameFollowsTheSwitchForAllUntilItHasItsOwn() {
        val all = SameSaves(all = true)
        assertTrue(all.keeps("/a") && all.any)
        assertEquals(mapOf("/a" to false), all.with("/a", false).games)
        assertEquals(all, all.with("/a", false).with("/a", true))
    }
}
