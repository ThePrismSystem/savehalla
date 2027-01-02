package io.github.theprismsystem.savehalla.core.store

/** What Android and Java say of a write that found no space, or no more than the app may use. */
private val NO_SPACE = listOf("ENOSPC", "EDQUOT", "No space left")

/** Whether this, or what caused it, is a write that failed because the storage is full. */
val Throwable.isFullStorage: Boolean
    get() =
        generateSequence(this) { it.cause }.any { error ->
            NO_SPACE.any { it in error.message.orEmpty() }
        }
