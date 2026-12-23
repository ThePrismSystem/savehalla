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
    fun differentSystemsDiffer() {
        assertFalse(PlatformSlugs.same("genesis", "sega32"))
    }
}
