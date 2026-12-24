package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.romm.RommException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Why an emulator's sync run stopped early. [Retry] is worth running again soon; [Stop] waits for
 * the next close or check.
 */
sealed interface RunFailure {
    val message: String

    data class Retry(
        override val message: String,
    ) : RunFailure

    data class Stop(
        override val message: String,
    ) : RunFailure
}

private const val SERVER_ERROR = 500

/** Sorts what a run threw: storage and RomM being unreachable or failing are retried, anything else stops. */
fun runFailureOf(e: Throwable): RunFailure {
    if (e is CancellationException) throw e
    val message = e.message ?: e::class.simpleName.orEmpty()
    return when {
        e is RommException.Http -> if (e.code >= SERVER_ERROR) RunFailure.Retry(message) else RunFailure.Stop(message)
        e is IOException || e is RommException.Unreachable -> RunFailure.Retry(message)
        else -> RunFailure.Stop(message)
    }
}
