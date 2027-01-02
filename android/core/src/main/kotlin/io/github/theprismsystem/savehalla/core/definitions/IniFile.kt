package io.github.theprismsystem.savehalla.core.definitions

import java.util.TreeMap

/**
 * Reads the INI files emulators write. Sections and keys match in any case and a value loses the quotes round
 * it, as in Dolphin and PCSX2. Keys before any section go in the section named "".
 */
object IniFile {
    /** A `key = value` line, the value as written, and the section it's in. The section is null before any. */
    class Entry(
        val section: String?,
        val key: String,
        val value: String,
    ) {
        fun isIn(section: String?) = this.section.equals(section, ignoreCase = true)
    }

    /** Every setting in the order of the file, repeated keys included. */
    fun entries(text: String): List<Entry> {
        val entries = mutableListOf<Entry>()
        var section: String? = null
        // PPSSPP starts its files with a byte order mark (IniFile.cpp, Save).
        for (raw in text.removePrefix("\uFEFF").lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith(";") || line.startsWith("#") -> Unit
                line.startsWith("[") && line.endsWith("]") -> section = line.substring(1, line.length - 1).trim()
                '=' in line ->
                    entries += Entry(section, line.substringBefore('=').trim(), line.substringAfter('=').trim())
            }
        }
        return entries
    }

    /** The settings by section, the last of a repeated key winning. */
    fun parse(text: String): Map<String, Map<String, String>> {
        val sections = anyCase<MutableMap<String, String>>()
        entries(text).forEach {
            sections.getOrPut(it.section.orEmpty()) { anyCase() }[it.key] = it.value.removeSurrounding("\"")
        }
        return sections
    }

    /**
     * The sections of [text] that are a game's own, each as the text of an INI file: `<section>.<key>` in them is
     * [key][Setting.key] in that section.
     */
    fun gameSections(text: String): Map<String, String> =
        entries(text)
            .filter { it.section != null && '.' in it.key }
            .groupBy({ it.section.orEmpty() }) {
                "[${it.key.substringBefore('.')}]\n${it.key.substringAfter('.')} = ${it.value}\n"
            }.mapValues { it.value.joinToString("") }

    private fun <T> anyCase() = TreeMap<String, T>(String.CASE_INSENSITIVE_ORDER)
}

/** The value of [key] in any of [sections] of these parsed files. The last file wins, and in it the last section. */
internal fun List<Map<String, Map<String, String>>>.last(
    sections: List<String>,
    key: String,
): String? = flatMap { ini -> sections.mapNotNull { ini[it]?.get(key) } }.lastOrNull()
