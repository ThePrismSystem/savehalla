package io.github.theprismsystem.savehalla.core.start

/**
 * The start file for handhelds whose firmware has a "Run script as Root" menu: the player picks it
 * there, and the menu runs it one line at a time, so it holds the start command alone.
 */
object StartFile {
    /** The starter id the helper reports when this file started it. */
    const val STARTER = "script"
    const val FOLDER = "Download/SaveHalla"
    const val NAME = "start-savehalla.sh"

    /** Where the file is, from the top of shared storage, as the firmware's file picker shows it. */
    const val PATH = "$FOLDER/$NAME"

    fun text(command: String): String = "$command\n"
}
