package io.github.theprismsystem.savehalla.core.upload

import java.io.File
import java.io.IOException

/** The files a game is made of: the file itself, then the tracks a cue sheet or gdi names. */
internal object DiscFiles {
    private val CUE = Regex("""^\s*FILE\s+(?:"([^"]+)"|(\S+))(?:\s|$)""", RegexOption.IGNORE_CASE)
    private val GDI = Regex("""^\s*\d+\s+\d+\s+\d+\s+\d+\s+(?:"([^"]+)"|(\S+))\s+\d+""")

    /** The track files the cue or gdi [sheet] names, there or not; none for any other file. */
    fun tracks(sheet: File): List<File> {
        val line =
            when (sheet.extension.lowercase()) {
                "cue" -> CUE
                "gdi" -> GDI
                else -> return emptyList()
            }
        return sheet
            .readLines()
            .mapNotNull { text ->
                line
                    .find(text)
                    ?.groupValues
                    ?.drop(1)
                    ?.firstOrNull { it.isNotEmpty() }
            }.distinct()
            .map { File(sheet.parentFile, it) }
    }

    /** Null for a game that can't go file by file: a multi-disc playlist, or a sheet naming a missing track. */
    fun of(file: File): List<File>? =
        if (file.extension.equals("m3u", ignoreCase = true)) {
            null
        } else {
            try {
                tracks(file).takeIf { tracks -> tracks.all { it.isFile } }?.let { listOf(file) + it }
            } catch (_: IOException) {
                null
            }
        }
}
