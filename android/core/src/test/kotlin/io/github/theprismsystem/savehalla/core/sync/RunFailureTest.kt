package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.romm.RommException
import kotlinx.coroutines.CancellationException
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RunFailureTest {
    @Test
    fun errorWithoutAMessageIsNamedByItsClass() =
        assertEquals(RunFailure.Retry("IOException"), runFailureOf(IOException()))

    @Test
    fun ioRetriesAndOtherErrorsStop() {
        assertEquals(RunFailure.Retry("disk full"), runFailureOf(IOException("disk full")))
        assertEquals(
            RunFailure.Retry("RomM can't be reached (IOException)"),
            runFailureOf(RommException.Unreachable(IOException())),
        )
        assertEquals(RunFailure.Retry("RomM answered 503"), runFailureOf(RommException.Http(503, null)))
        assertEquals(RunFailure.Stop("RomM answered 400"), runFailureOf(RommException.Http(400, null)))
        assertEquals(RunFailure.Stop("bad state"), runFailureOf(IllegalStateException("bad state")))
        assertEquals(RunFailure.Stop("IllegalArgumentException"), runFailureOf(IllegalArgumentException()))
        assertFailsWith<CancellationException> { runFailureOf(CancellationException("cancelled")) }
    }
}
