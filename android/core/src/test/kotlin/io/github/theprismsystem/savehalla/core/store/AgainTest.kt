package io.github.theprismsystem.savehalla.core.store

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AgainTest {
    @Test
    fun aReadThatFailedIsDoneAgain() =
        runTest {
            val noted = mutableListOf<String?>()
            var reads = 0
            val value =
                flow {
                    if (reads++ == 0) throw IOException("full")
                    emit(reads)
                }.againAfter(WAIT_MS) { noted += it.message }.first()
            assertEquals(2, value)
            assertEquals(listOf<String?>("full"), noted)
            assertEquals(WAIT_MS, currentTime)
        }

    @Test
    fun aBugIsNotHidden() =
        runTest {
            val broken = flow<Int> { error("a bug") }.againAfter(WAIT_MS) { error("noted") }
            assertEquals("a bug", assertFailsWith<IllegalStateException> { broken.first() }.message)
        }

    private companion object {
        const val WAIT_MS = 5_000L
    }
}
