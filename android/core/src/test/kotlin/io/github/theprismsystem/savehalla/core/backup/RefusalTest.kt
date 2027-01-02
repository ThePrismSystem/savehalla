package io.github.theprismsystem.savehalla.core.backup

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RefusalTest {
    @Test
    fun theErrorOfASaveInTheWayTellsWhichOnes() {
        val error = Refusal.Exists(listOf("SONIC", "RED, BLUE")).message
        assertTrue(Refusal.Exists.isOver(error, "SONIC"))
        assertTrue(Refusal.Exists.isOver(error, "RED, BLUE"))
        assertFalse(Refusal.Exists.isOver(error, "SON"))
        assertFalse(Refusal.Exists.isOver("IO: SONIC", "SONIC"))
    }
}
