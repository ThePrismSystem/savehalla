package io.github.theprismsystem.savehalla.core.definitions

import java.util.TreeMap

/**
 * Reads the INI files emulators write. Sections and keys match in any case and a value loses the quotes round
 * it, as in Dolphin and PCSX2. Keys before any section go in the section named "".
 */
object IniFile {
    fun parse(text: String): Map<String, Map<String, String>> {
        val sections = anyCase<MutableMap<String, String>>()
        var current = ""
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() || line.startsWith(";") || line.startsWith("#") -> Unit
                line.startsWith("[") && line.endsWith("]") -> {
                    current = line.substring(1, line.length - 1).trim()
                    sections.getOrPut(current) { anyCase() }
                }
                '=' in line -> {
                    val key = line.substringBefore('=').trim()
                    sections.getOrPut(current) { anyCase() }[key] =
                        line.substringAfter('=').trim().removeSurrounding("\"")
                }
            }
        }
        return sections
    }

    private fun <T> anyCase() = TreeMap<String, T>(String.CASE_INSENSITIVE_ORDER)
}
