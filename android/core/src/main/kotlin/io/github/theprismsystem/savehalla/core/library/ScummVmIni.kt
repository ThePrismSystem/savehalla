package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.definitions.IniFile
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/**
 * ScummVM's list of its games, `scummvm.ini`. Each game is a section with a `path`, and the section's name is that of
 * the game's saves.
 */
internal object ScummVmIni {
    /** The app's own settings. */
    private const val APP = "scummvm"

    /**
     * The folder of each game by its name. One with a save folder of its own isn't here, and neither is a second
     * one in the same folder.
     */
    fun games(text: String): Map<String, String> =
        IniFile
            .parse(text)
            .filter { (name, settings) -> !name.equals(APP, ignoreCase = true) && "savepath" !in settings }
            .mapNotNull { (name, settings) -> settings["path"]?.let(::path)?.let { name to it } }
            .distinctBy { (_, folder) -> folder }
            .toMap()

    /**
     * The path that [value] stands for, or null for a folder of an app that isn't storage. ScummVM writes a name
     * that some system can't have as `xn--` and its punycode, with 0x81 before each such character.
     */
    fun path(value: String): String? =
        DocumentTree.toPath(value.trimEnd('/').split('/').joinToString("/") { if (isEncoded(it)) decoded(it) else it })

    private fun isEncoded(name: String) = name.startsWith(PREFIX)

    private fun decoded(name: String): String {
        val points = Punycode.decode(name.removePrefix(PREFIX)) ?: return name
        val bytes = mutableListOf<Byte>()
        var at = 0
        while (at < points.size) {
            val isEscape = points[at] == ESCAPE && at + 1 < points.size
            if (isEscape && points[at + 1] != ITSELF) at++
            bytes += (if (isEscape && points[at] != ESCAPE) points[at] - SHIFT else points[at]).toByte()
            at += if (isEscape && points[at] == ESCAPE) 2 else 1
        }
        return try {
            Charsets.UTF_8
                .newDecoder()
                .decode(ByteBuffer.wrap(bytes.toByteArray()))
                .toString()
        } catch (_: CharacterCodingException) {
            name
        }
    }

    private const val PREFIX = "xn--"
    private const val ESCAPE = 0x81
    private const val ITSELF = 0x79
    private const val SHIFT = 0x80
}
