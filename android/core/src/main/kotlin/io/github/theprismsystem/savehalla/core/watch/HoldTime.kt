package io.github.theprismsystem.savehalla.core.watch

/**
 * How long the helper may hold a starting emulator, counted from the hold's start. [pullMs] of it are kept
 * for the download, the safety copy and the restore after the player answers. The last [restoreMs] are
 * kept clear, so a restore that starts in time also ends in it.
 */
class HoldTime(
    val limitMs: Long,
    private val pullMs: Long,
    private val restoreMs: Long,
) {
    /**
     * Whether a pull may start writing at [nowMs]. The helper lets the emulator run when the hold
     * reaches its limit, and a session that doesn't watch the emulator never hears that it did.
     */
    fun mayWrite(
        heldAtMs: Long,
        nowMs: Long,
    ): Boolean = nowMs < heldAtMs + limitMs - restoreMs

    /** How long the popup can wait for an answer at [nowMs] and still leave the pull its time. */
    fun answerWindowMs(
        heldAtMs: Long,
        nowMs: Long,
    ): Long = (heldAtMs + limitMs - pullMs - nowMs).coerceAtLeast(0)

    companion object {
        /** Android 15 ends an app that hasn't finished starting 15 seconds after it was told to. */
        private const val LIMITED_SINCE = 35

        val LONG = HoldTime(limitMs = 60_000, pullMs = 15_000, restoreMs = 5_000)
        val SHORT = HoldTime(limitMs = 13_000, pullMs = 5_000, restoreMs = 2_000)

        /** The time on a device with Android's API level [sdk]. */
        fun on(sdk: Int): HoldTime = if (sdk >= LIMITED_SINCE) SHORT else LONG
    }
}
