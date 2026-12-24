package io.github.theprismsystem.savehalla.core.sync

private const val MAX_CAUSES = 8

/**
 * [this] and its causes for the log: each one's class and where it was thrown. Messages are left
 * out, since a network error's message can name the server.
 */
fun Throwable.forLog(): String =
    generateSequence(this) { it.cause }.take(MAX_CAUSES).joinToString(" <- ") { e ->
        e.javaClass.simpleName +
            e.stackTrace
                .firstOrNull()
                ?.let { " at $it" }
                .orEmpty()
    }
