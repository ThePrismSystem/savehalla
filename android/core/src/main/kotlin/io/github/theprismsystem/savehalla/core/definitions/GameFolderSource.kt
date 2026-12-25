package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.w3c.dom.Element
import java.io.IOException

/**
 * A setting of the emulator's that names the folders its games are in. [file] is a [PathTemplate],
 * where `{root}` is the emulator's save root. An `ini` source takes every value in [section] whose key
 * matches [keyPattern], repeated keys included, split on `;`. An `xml-list` source takes the text of
 * every [element], a path such as `GamePaths/Entry`. A `prefs-xml` source names one folder under [key],
 * and a `prefs-json-list` source a JSON list of folders under [key].
 */
@Serializable
data class GameFolderSource(
    val file: String,
    val format: SourceFormat,
    val section: String? = null,
    val keyPattern: String? = null,
    val element: String? = null,
    val key: String? = null,
) {
    init {
        when (format) {
            SourceFormat.INI -> requireNotNull(keyPattern) { "An INI source needs a key pattern" }
            SourceFormat.XML_LIST -> requireNotNull(element) { "An xml-list source needs an element" }
            SourceFormat.PREFS_JSON_LIST -> requireNotNull(key) { "A prefs-json-list source needs a key" }
            // The other formats read as a save root does, which checks its own fields.
            else -> SaveRootSource(file, format, key)
        }
    }

    /**
     * The folders [text] names, as paths; links to anything but a storage volume are left out. A file that
     * can't be read as its format throws.
     */
    fun read(text: String): List<String> =
        when (format) {
            SourceFormat.INI -> iniValues(text).flatMap { it.trim().removeSurrounding("\"").split(';') }
            SourceFormat.XML_LIST -> xmlValues(text)
            SourceFormat.PREFS_JSON_LIST -> jsonListValues(text)
            else -> listOfNotNull(SaveRootSource(file, format, key).read(text))
        }.map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { DocumentTree.toPath(it) }

    private fun iniValues(text: String): List<String> {
        val pattern = Regex(requireNotNull(keyPattern) { "An INI source needs a key pattern" }, RegexOption.IGNORE_CASE)
        var current: String? = null
        return text
            .lineSequence()
            .map { it.trim() }
            .mapNotNull { line ->
                when {
                    line.startsWith("[") && line.endsWith("]") -> {
                        current = line.substring(1, line.length - 1).trim()
                        null
                    }
                    !current.equals(section, ignoreCase = true) || '=' !in line -> null
                    pattern.matches(line.substringBefore('=').trim()) -> line.substringAfter('=')
                    else -> null
                }
            }.toList()
    }

    /** The preference's JSON list. */
    private fun jsonListValues(text: String): List<String> {
        val list = SaveRootSource(file, SourceFormat.PREFS_XML, key).read(text) ?: return emptyList()
        return try {
            Json.decodeFromString<List<String>>(list)
        } catch (e: SerializationException) {
            throw IOException("A settings file's list of game folders can't be read", e)
        }
    }

    private fun xmlValues(text: String): List<String> {
        val path = requireNotNull(element) { "An xml-list source needs an element" }.split('/')
        val nodes = XmlText.parse(text)?.getElementsByTagName(path.last()) ?: return emptyList()
        return (0 until nodes.length)
            .map { nodes.item(it) as Element }
            .filter { node ->
                path.dropLast(1).reversed().withIndex().all { (i, name) ->
                    node.ancestor(i + 1)?.tagName ==
                        name
                }
            }.map { it.textContent }
    }

    private fun Element.ancestor(levels: Int): Element? {
        var node: Element? = this
        repeat(levels) { node = node?.parentNode as? Element }
        return node
    }
}
