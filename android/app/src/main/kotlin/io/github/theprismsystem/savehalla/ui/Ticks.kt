package io.github.theprismsystem.savehalla.ui

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Ticks at once and then every [everyMs], so a screen notices what no store tells it of. */
internal fun tickEvery(everyMs: Long): Flow<Unit> = flow { while (true) emit(Unit).also { delay(everyMs) } }
