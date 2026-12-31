package io.github.theprismsystem.savehalla.core.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmulatorLocksTest {
    private val locks = EmulatorLocks()
    private val done = mutableListOf<String>()

    @Test
    fun oneEmulatorsWorkRunsInTurn() =
        runBlocking {
            val release = CompletableDeferred<Unit>()
            val first =
                launch {
                    locks.alone("org.a") {
                        release.await()
                        done += "first"
                    }
                }
            yield()
            val second = launch { locks.alone("org.a") { done += "second" } }
            locks.alone("org.b") { done += "other" }
            assertNull(locks.aloneWithin(setOf("org.a"), 100) { done += "too late" })
            release.complete(Unit)
            first.join()
            second.join()
            assertEquals(listOf("other", "first", "second"), done)
            assertEquals("free", locks.aloneWithin(setOf("org.a"), 0) { "free" })
            // The lock is given back, so the next one gets it.
            assertEquals("again", locks.aloneWithin(setOf("org.a"), 0) { "again" })
        }

    @Test
    fun aLongWaitForIdleIsGivenUp() =
        runBlocking {
            val release = CompletableDeferred<Unit>()
            val upload = launch { locks.alone("uploads") { release.await() } }
            yield()
            assertNull(locks.allIdleWithin(100) { done += "too soon" })
            assertEquals("new work", locks.alone("org.a") { "new work" })
            release.complete(Unit)
            upload.join()
            assertEquals("idle", locks.allIdleWithin(0) { "idle" })
            assertTrue(done.isEmpty())
        }

    @Test
    fun emulatorsThatShareAFolderTakeTurns() =
        runBlocking {
            val release = CompletableDeferred<Unit>()
            val first =
                launch {
                    locks.alone(setOf("org.b", "/shared")) {
                        release.await()
                        done += "first"
                    }
                }
            yield()
            assertNull(locks.aloneWithin(setOf("org.a", "/shared"), 0) { "too soon" })
            // The one it got first is given back.
            assertEquals("free", locks.aloneWithin(setOf("org.a"), 0) { "free" })
            release.complete(Unit)
            first.join()
            assertEquals("now", locks.aloneWithin(setOf("org.a", "/shared"), 0) { "now" })
        }

    @Test
    fun waitsForEveryEmulatorToBeIdle() =
        runBlocking {
            assertEquals("none", locks.withAllIdle { "none" })
            locks.alone("org.b") { }
            val release = CompletableDeferred<Unit>()
            val work =
                launch {
                    locks.alone("org.a") {
                        release.await()
                        done += "work"
                    }
                }
            yield()
            val idle = launch { locks.withAllIdle { done += "idle" } }
            yield()
            release.complete(Unit)
            work.join()
            idle.join()
            assertEquals(listOf("work", "idle"), done)
        }
}
