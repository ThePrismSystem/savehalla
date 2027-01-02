package io.github.theprismsystem.savehalla.core.store

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen
import java.io.IOException

/**
 * This flow, started again [waitMs] after a file could not be read or written, as on a full storage. [note] hears
 * of each such failure. Any other failure goes through.
 */
fun <T> Flow<T>.againAfter(
    waitMs: Long,
    note: (IOException) -> Unit,
): Flow<T> =
    retryWhen { e, _ ->
        if (e is IOException) {
            note(e)
            delay(waitMs)
        }
        e is IOException
    }
