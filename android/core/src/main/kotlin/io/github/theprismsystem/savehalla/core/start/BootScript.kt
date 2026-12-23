package io.github.theprismsystem.savehalla.core.start

import io.github.theprismsystem.savehalla.core.helper.FileOwnership
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The firmware's boot script, which AYN handhelds run as root at boot, holding at most one line
 * that starts the helper through [StartFile.STARTER].
 */
class BootScript(
    private val file: File,
    private val ownership: FileOwnership,
) {
    /**
     * Adds [line] when [enabled], dropping any earlier helper line, such as one for an older
     * version; false when the firmware has no boot script. The new script is written beside the
     * old one with its owner, mode and SELinux label, then takes its place whole, so a failed write
     * leaves the old script and every other line in it as they were.
     */
    fun set(
        line: String,
        enabled: Boolean,
    ): Boolean {
        if (!file.isFile) return false
        val others = file.readLines().filterNot { StartCommand.startsHelper(it, StartFile.STARTER) }
        val lines = if (enabled) others + line else others
        val text = lines.joinToString("\n", postfix = "\n")
        if (text != file.readText()) replace(text)
        return true
    }

    /** Puts [line] in place of an earlier helper line; adds none when start at boot is off. */
    fun refresh(line: String): Boolean =
        file.isFile &&
            file.readLines().any { StartCommand.startsHelper(it, StartFile.STARTER) } &&
            set(line, enabled = true)

    private fun replace(text: String) {
        val next = File(file.parentFile, ".${file.name}.savehalla")
        try {
            FileOutputStream(next).use {
                it.write(text.toByteArray())
                it.fd.sync()
            }
            ownership.likeFile(file, next)
            Files.move(next.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            next.delete()
        }
    }
}
