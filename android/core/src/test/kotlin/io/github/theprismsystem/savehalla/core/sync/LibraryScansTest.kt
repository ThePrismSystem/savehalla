package io.github.theprismsystem.savehalla.core.sync

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LibraryScansTest : EmulatorSyncFixture() {
    /** Each emulator has its own sync, and all start at once after the setup. */
    @Test
    fun aSyncWaitsForTheScanOfAnotherAndUsesIt() {
        write(gci)
        val scanning = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        val looks = AtomicInteger()
        onClock = {
            if (looks.incrementAndGet() == 1) {
                scanning.countDown()
                goOn.await(WAIT_S, TimeUnit.SECONDS)
            } else {
                // A second scan would list this one.
                File(games, "late.iso").writeText("late")
            }
        }
        val first = thread { sync() }
        assertTrue(scanning.await(WAIT_S, TimeUnit.SECONDS))
        val second = thread { sync() }
        second.join(LONG_ENOUGH_MS)
        assertEquals(1, looks.get())
        goOn.countDown()
        first.join()
        second.join()
        assertEquals(2, looks.get())
        assertEquals(listOf(disc.path), library.read().games.map { it.path })
    }

    private companion object {
        const val WAIT_S = 10L
        const val LONG_ENOUGH_MS = 300L
    }
}
