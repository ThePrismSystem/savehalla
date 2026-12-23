package io.github.theprismsystem.savehalla.core.upload

import java.io.File
import java.io.IOException

/** The files a game is made of: the file itself, then the tracks a cue sheet or gdi names. */
internal object DiscFiles {
    private val CUE = Regex("""^\s*FILE\s+(?:"([^"]+)"|(\S+))\s""", RegexOption.IGNORE_CASE)
    private val GDI = Regex("""^\s*\d+\s+\d+\s+\d+\s+\d+\s+(?:"([^"]+)"|(\S+))\s+\d+""")

    /** Null for a game that can't go file by file: a multi-disc playlist, or a sheet naming a missing track. */
    fun of(file: File): List<File>? =
        when (file.extension.lowercase()) {
            "cue" -> listed(file, CUE)
            "gdi" -> listed(file, GDI)
            "m3u" -> null
            else -> listOf(file)
        }

    private fun listed(
        file: File,
        line: Regex,
    ): List<File>? {
        val lines =
            try {
                file.readLines()
            } catch (_: IOException) {
                return null
            }
        val tracks =
            lines
                .mapNotNull { text ->
                    line
                        .find(text)
                        ?.groupValues
                        ?.drop(1)
                        ?.firstOrNull { it.isNotEmpty() }
                }.distinct()
                .map { File(file.parentFile, it) }
        return if (tracks.all { it.isFile }) listOf(file) + tracks else null
    }
}
