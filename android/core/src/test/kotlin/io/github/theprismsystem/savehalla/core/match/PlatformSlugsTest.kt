package io.github.theprismsystem.savehalla.core.match

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlatformSlugsTest {
    @Test
    fun rommsSegaSlugs() {
        assertTrue(PlatformSlugs.same("genesis", "genesis-slash-megadrive"))
        assertTrue(PlatformSlugs.same("32x", "sega32"))
        assertTrue(PlatformSlugs.same("dreamcast", "dc"))
    }

    @Test
    fun switchTwoGamesAreSwitchGamesToSigil() {
        assertTrue(PlatformSlugs.same("switch-2", "switch"))
    }

    @Test
    fun rommsOffshootsOfASystem() {
        mapOf("new-nintendo-3ds" to "3ds", "nintendo-dsi" to "nds", "psp-minis" to "psp", "switch-2" to "switch")
            .forEach { (offshoot, system) ->
                assertTrue(PlatformSlugs.same(offshoot, system))
                assertTrue(PlatformSlugs.isOffshoot(offshoot))
                assertFalse(PlatformSlugs.isOffshoot(system))
            }
    }

    @Test
    fun differentSystemsDiffer() {
        assertFalse(PlatformSlugs.same("genesis", "sega32"))
    }
}
