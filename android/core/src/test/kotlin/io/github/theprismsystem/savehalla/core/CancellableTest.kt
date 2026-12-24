package io.github.theprismsystem.savehalla.core

import kotlinx.coroutines.CancellationException
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class CancellableTest {
    @Test
    fun cancellationGoesThrough() {
        // Caught, a cancelled screen's job would carry on as if the call had failed.
        assertFailsWith<CancellationException> { runCancellable { throw CancellationException("left the screen") } }
    }

    @Test
    fun otherFailuresAreCaught() {
        assertIs<IOException>(runCancellable { throw IOException("down") }.exceptionOrNull())
        assertEquals(Result.success(3), runCancellable { 3 })
    }
}
