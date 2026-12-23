package io.github.theprismsystem.savehalla.core.definitions

/** Reads the INI files emulators write. Keys before any section go in the section named "". */
object IniFile {
    fun parse(text: String): Map<String, Map<String, String>> {
        val sections = linkedMapOf<String, MutableMap<String, String>>()
        var current = ""
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() || line.startsWith(";") || line.startsWith("#") -> Unit
                line.startsWith("[") && line.endsWith("]") -> {
                    current = line.substring(1, line.length - 1).trim()
                    sections.getOrPut(current) { linkedMapOf() }
                }
                '=' in line -> {
                    val key = line.substringBefore('=').trim()
                    sections.getOrPut(current) { linkedMapOf() }[key] = line.substringAfter('=').trim()
                }
            }
        }
        return sections
    }
}
