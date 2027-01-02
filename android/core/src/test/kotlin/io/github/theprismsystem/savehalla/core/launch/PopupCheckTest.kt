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
        others: Set<String> = emptySet(),
        running: Boolean = false,
        canShow: Boolean = true,
    ) = runBlocking {
        mayOfferPull(
            warm,
            others,
            {
                asked += "running $it"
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
        assertEquals(listOf("popup"), asked)
    }

    @Test
    fun aProcessThatRanBeforeKeepsItsSave() {
        // It has the old save in memory and would write it over the new one.
        assertFalse(offers(warm = true, others = setOf("org.other")))
        assertEquals(emptyList(), asked)
    }

    @Test
    fun anotherBuildThatRunsWithTheSameFolderKeepsItsSave() {
        assertFalse(offers(others = setOf("org.other"), running = true))
        assertEquals(listOf("running [org.other]"), asked)
        assertTrue(offers(others = setOf("org.other"), running = false))
    }

    @Test
    fun withoutThePopupNothingIsOffered() {
        assertFalse(offers(canShow = false))
    }
}
