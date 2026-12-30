package io.github.theprismsystem.savehalla.core.library

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class LongReadsTest {
    @Test
    fun aHashWaitsForTheLaunchCheck() =
        runBlocking {
            val done = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            val check =
                launch {
                    LongReads.pausedFor {
                        started.complete(Unit)
                        done.await()
                    }
                }
            started.await()
            val hash = async(Dispatchers.IO) { FileHasher.hash(ByteArrayInputStream("save".toByteArray())) }
            delay(100)
            assertFalse(hash.isCompleted)
            done.complete(Unit)
            check.join()
            assertEquals("55663ade", hash.await().crc32)
        }

    @Test
    fun aCheckThatFailsLetsReadsGoOn() {
        assertFailsWith<IllegalStateException> { runBlocking { LongReads.pausedFor { error("gone") } } }
        LongReads.awaitTurn()
    }
}
