package io.github.theprismsystem.savehalla.core.start

import java.io.File

/**
 * The firmware's boot script, which AYN handhelds run as root at boot, holding at most one line
 * that starts the helper through [StartFile.STARTER].
 */
class BootScript(
    private val file: File,
) {
    /**
     * Adds [line] when [enabled], dropping any earlier helper line, such as one for an older
     * version; false when the firmware has no boot script. The file is rewritten in place, so it
     * keeps its owner, mode and SELinux label.
     */
    fun set(
        line: String,
        enabled: Boolean,
    ): Boolean {
        if (!file.isFile) return false
        val others = file.readLines().filterNot { StartCommand.startsHelper(it, StartFile.STARTER) }
        val lines = if (enabled) others + line else others
        val text = lines.joinToString("\n", postfix = "\n")
        if (text != file.readText()) file.writeText(text)
        return true
    }
}
