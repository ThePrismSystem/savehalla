package io.github.theprismsystem.savehalla.core.store

import kotlin.test.Test
import kotlin.test.assertEquals

class RememberedTest {
    @Test
    fun itIsMadeAgainOnlyForOtherObjects() {
        val remembered = Remembered<Int>()
        var made = 0
        val make = { ++made }
        val first = listOf("a", "b")
        assertEquals(1, remembered.from(first, make))
        assertEquals(1, remembered.from(first.toList(), make))
        // An equal list that a store read anew is another object.
        val again = StringBuilder("b").toString()
        assertEquals(2, remembered.from(listOf("a", again), make))
        assertEquals(3, remembered.from(listOf("a"), make))
        assertEquals(3, remembered.from(listOf("a"), make))
    }
}
