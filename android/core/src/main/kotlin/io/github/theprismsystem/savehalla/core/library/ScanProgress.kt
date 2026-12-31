package io.github.theprismsystem.savehalla.core.library

/**
 * How far a scan of the game folders is. It first looks at every file to find the games, then with [reading]
 * lists each game.
 */
data class ScanProgress(
    val done: Int,
    val total: Int,
    val reading: Boolean,
) {
    /** Of the whole scan, from 0 to 1. Each of the two parts is half of it. */
    val fraction: Float
        get() {
            val part = if (total == 0) 1f else done.toFloat() / total
            return if (reading) HALF + part * HALF else part * HALF
        }

    private companion object {
        const val HALF = 0.5f
    }
}
