package io.github.theprismsystem.savehalla.core.start

/**
 * The start file for devices whose firmware has a "Run script as Root" menu. The player chooses it
 * there. The menu runs it one line at a time, so it holds the start command alone.
 */
object StartFile {
    /** The starter id the helper reports when this file started it. */
    const val STARTER = "script"
    const val FOLDER = "Download/SaveHalla"
    const val NAME = "start-savehalla.sh"

    /** Where the file is, from the top of shared storage, as the firmware's file picker shows it. */
    const val PATH = "$FOLDER/$NAME"

    /** How long the file may wait for the player. The longer it lies there, the longer another app can change it. */
    const val KEPT_MS = 5 * 60_000L

    /** Whether the file, last changed at [changedMs], is left over. A time in the future is not SaveHalla's. */
    fun isLeftOver(
        changedMs: Long,
        nowMs: Long,
    ): Boolean = nowMs - changedMs !in 0..KEPT_MS

    fun text(command: String): String = "$command\n"
}
