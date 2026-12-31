package io.github.theprismsystem.savehalla.core.romm

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayedTest {
    @Test
    fun aLabelSaysWhenAndInWhat() {
        val played = Played(1_798_736_700_000, "Dolphin (dev)")
        assertEquals("Played 2026-12-31 17:05 UTC in Dolphin (dev)", played.label)
        assertEquals(played, Played.from(listOf("my best run", played.label)))
    }

    @Test
    fun otherLabelsSayNothing() {
        assertNull(Played.from(emptyList()))
        assertNull(Played.from(listOf("Played twice", "Played 2026-99-31 17:05 UTC in Dolphin")))
    }
}
