package io.github.theprismsystem.savehalla.helper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppWakerTest {
    @Test
    fun failedBroadcastIsTriedOnceMore() {
        val codes = ArrayDeque(listOf(255, 0))
        val failed = mutableListOf<Int>()
        assertTrue(runTwice({ codes.removeFirst() }) { failed += it })
        assertEquals(listOf(255), failed)
    }

    @Test
    fun twoFailuresAreBothReported() {
        val failed = mutableListOf<Int>()
        assertFalse(runTwice({ 1 }) { failed += it })
        assertEquals(listOf(1, 1), failed)
    }

    @Test
    fun aBroadcastThatWorksRunsOnce() {
        var runs = 0
        assertTrue(runTwice({ 0.also { runs++ } }) { error("nothing failed") })
        assertEquals(1, runs)
    }
}
