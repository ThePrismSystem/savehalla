package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.w3c.dom.Document
import org.w3c.dom.Element

@Serializable
enum class SourceFormat {
    /** An Android shared preferences file; the value is the `<string>` named by the key. */
    @SerialName("prefs-xml")
    PREFS_XML,

    /** A text file whose first line is the value. */
    @SerialName("text")
    TEXT,

    /** An INI file: a save root is [SaveRootSource.key] in its section; game folders take every key that matches. */
    @SerialName("ini")
    INI,

    /** A TOML file: [SaveRootSource.key] in its table, a string in double or single quotes. */
    @SerialName("toml")
    TOML,

    /** An XML file listing values as elements; used for game folders. */
    @SerialName("xml-list")
    XML_LIST,

    /** A YAML file whose top-level `key: value` line holds the value. */
    @SerialName("yaml-key")
    YAML_KEY,

    /** An Android shared preferences file whose `<string>` under the key is a JSON list; used for game folders. */
    @SerialName("prefs-json-list")
    PREFS_JSON_LIST,
}

/**
 * A file of the emulator's ([file] is a [PathTemplate]) that names its save root, or the folder that
 * holds it in [subfolder]. With [onlyIf], a prefs-xml
 * value counts only while another preference says it's in use: an emulator can keep a custom folder's path
 * after switching back to its default one.
 */
@Serializable
data class SaveRootSource(
    val file: String,
    val format: SourceFormat,
    val key: String? = null,
    val onlyIf: PreferenceCondition? = null,
    val subfolder: String? = null,
    /** For an INI file, the section [key] is in. */
    val section: String? = null,
) {
    /** The save root as a path: the folder [text] names, below [base] when it's relative, and [subfolder] under it. */
    fun rootFrom(
        text: String,
        base: String? = null,
    ): String? {
        val folder =
            read(text)?.let { DocumentTree.toPath(it) ?: base?.let { dir -> "$dir/${it.removePrefix("./")}" } }
                ?: return null
        return if (subfolder == null) folder else "$folder/$subfolder"
    }

    /** The save root the file's [text] names: a path or a document tree link, or null. */
    fun read(text: String): String? =
        when (format) {
            SourceFormat.TEXT -> text.lineSequence().firstOrNull()?.trim()
            SourceFormat.YAML_KEY -> yamlValue(text)
            SourceFormat.INI -> iniValue(text)?.removeSurrounding("\"")
            SourceFormat.TOML -> iniValue(text)?.let(::tomlString)
            SourceFormat.XML_LIST, SourceFormat.PREFS_JSON_LIST ->
                error("$format names game folders, not a save root")
            SourceFormat.PREFS_XML ->
                XmlText.parse(text)?.let { prefs ->
                    prefs
                        .preference(requireNotNull(key) { "prefs-xml needs a key" })
                        ?.textContent
                        ?.takeIf { onlyIf == null || prefs.value(onlyIf.key) == onlyIf.value }
                }
        }?.ifEmpty { null }

    /** [key]'s value in [section], as written. */
    private fun iniValue(text: String): String? {
        val name = requireNotNull(key) { "An INI save root needs a key" }
        var current: String? = null
        return text
            .lineSequence()
            .map { it.trim() }
            .firstNotNullOfOrNull { line ->
                when {
                    line.startsWith("[") && line.endsWith("]") -> {
                        current = line.substring(1, line.length - 1).trim()
                        null
                    }
                    current == section && '=' in line && line.substringBefore('=').trim() == name ->
                        line.substringAfter('=').trim()
                    else -> null
                }
            }
    }

    /** A TOML string in double or single quotes, without a comment after it, which XenDroid's default config has. */
    private fun tomlString(value: String): String? {
        val quote = value.firstOrNull()?.takeIf { it == '"' || it == '\'' } ?: return value.substringBefore('#').trim()
        val end = value.indexOf(quote, 1)
        return if (end < 0) null else value.substring(1, end)
    }

    private fun yamlValue(text: String): String? {
        val name = requireNotNull(key) { "yaml-key needs a key" }
        return text
            .lineSequence()
            .firstOrNull { it.startsWith("$name:") }
            ?.substringAfter(':')
            ?.trim()
            ?.removeSurrounding("\"")
            ?.removeSurrounding("'")
            ?.trimEnd('/')
    }
}

/** The preference [name] in a shared preferences file's [text], of any type, as [value] reads it. */
internal fun preferenceValue(
    text: String,
    name: String,
): String? = XmlText.parse(text)?.value(name)

private fun Document.preference(name: String): Element? {
    val nodes = documentElement.childNodes
    return (0 until nodes.length)
        .map(nodes::item)
        .filterIsInstance<Element>()
        .firstOrNull { it.getAttribute("name") == name }
}

/** A preference of any type: a string's text, or the `value` of a number or boolean. */
private fun Document.value(name: String): String? =
    preference(name)?.let { if (it.tagName == "string") it.textContent else it.getAttribute("value") }

/** The preference [key] must hold [value]. */
@Serializable
data class PreferenceCondition(
    val key: String,
    val value: String,
)
