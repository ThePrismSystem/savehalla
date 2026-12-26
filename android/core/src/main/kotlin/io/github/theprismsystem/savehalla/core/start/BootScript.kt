package io.github.theprismsystem.savehalla.core.start

import io.github.theprismsystem.savehalla.core.helper.FileOwnership
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The firmware's boot script, which AYN devices run as root at boot. It holds at most one line that
 * starts the helper through [StartFile.STARTER].
 */
class BootScript(
    private val file: File,
    private val ownership: FileOwnership,
    /** Whether only root or Android itself owns the script. No other app's file is worth adding a root command to. */
    private val trusted: (File) -> Boolean,
) {
    /**
     * Adds [line] when [enabled], dropping any earlier helper line, such as one for an older
     * version. False when the firmware has no boot script.
     *
     * The new script is written beside the old one with its owner, mode and SELinux label, then
     * takes its place whole. So a failed write leaves the old script and every other line in it as
     * they were. Only its owner can write the new one. A script that isn't [trusted] throws.
     */
    fun set(
        line: String,
        enabled: Boolean,
    ): Boolean {
        if (!file.isFile) return false
        if (!trusted(
                file,
            )
        ) {
            throw IOException("The firmware's boot script belongs to an app, so SaveHalla left it alone")
        }
        val others = file.readLines().filterNot { StartCommand.startsHelper(it, StartFile.STARTER) }
        val lines = if (enabled) others + line else others
        val text = lines.joinToString("\n", postfix = "\n")
        if (text != file.readText()) replace(text)
        return true
    }

    /** Puts [line] in place of an earlier helper line. Adds none when start at boot is off. */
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
            next.setWritable(false, false)
            next.setWritable(true, true)
            Files.move(next.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            next.delete()
        }
    }
}
