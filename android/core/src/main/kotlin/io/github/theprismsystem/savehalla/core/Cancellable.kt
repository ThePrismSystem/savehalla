package io.github.theprismsystem.savehalla.core

import kotlinx.coroutines.CancellationException

/**
 * [runCatching] for code that suspends: a coroutine's cancellation goes through instead of being
 * caught as a failure, so a cancelled job stops.
 */
inline fun <T> runCancellable(block: () -> T): Result<T> =
    runCatching(block).onFailure { if (it is CancellationException) throw it }
