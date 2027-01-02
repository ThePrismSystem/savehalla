package io.github.theprismsystem.savehalla.core.launch

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PopupCheckTest {
    private val asked = mutableListOf<String>()

    private fun offers(
        warm: Boolean = false,
        running: Boolean = false,
        canShow: Boolean = true,
    ) = runBlocking {
        mayOfferPull(
            warm,
            {
                asked += "running"
                running
            },
            {
                asked += "popup"
                canShow
            },
        )
    }

    @Test
    fun aColdStartAloneIsOffered() {
        assertTrue(offers())
        assertEquals(listOf("running", "popup"), asked)
    }

    @Test
    fun aProcessThatRanBeforeKeepsItsSave() {
        // It has the old save in memory and would write it over the new one.
        assertFalse(offers(warm = true))
        assertEquals(emptyList(), asked)
    }

    @Test
    fun anotherProcessThatRunsWithTheSameSaveKeepsIt() {
        assertFalse(offers(running = true))
        assertEquals(listOf("running"), asked)
    }

    @Test
    fun withoutThePopupNothingIsOffered() {
        assertFalse(offers(canShow = false))
    }
}
