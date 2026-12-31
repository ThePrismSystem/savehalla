package io.github.theprismsystem.savehalla.core.sync

import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File
import java.io.IOException

/** What a zip archive lists, also one packed in a way Java's own reader refuses, such as PCSX2's states. */
internal object ZipNames {
    /** The names of the entries in [file], or null when it's no whole zip. */
    fun of(file: File): List<String>? =
        try {
            ZipFile
                .builder()
                .setFile(file)
                .get()
                .use { zip -> zip.entries.toList().map { it.name } }
        } catch (_: IOException) {
            null
        }
}
