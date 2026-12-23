package io.github.theprismsystem.savehalla.core.definitions

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.SAXException
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

@Serializable
enum class SourceFormat {
    /** An Android shared preferences file; the value is the `<string>` named by the key. */
    @SerialName("prefs-xml")
    PREFS_XML,

    /** A text file whose first line is the value. */
    @SerialName("text")
    TEXT,

    /** An INI file; used for game folders, whose keys can repeat. */
    @SerialName("ini")
    INI,

    /** An XML file listing values as elements; used for game folders. */
    @SerialName("xml-list")
    XML_LIST,

    /** A YAML file whose top-level `key: value` line holds the value. */
    @SerialName("yaml-key")
    YAML_KEY,
}

/**
 * A file of the emulator's ([file] is a [PathTemplate]) that names its save root. With [onlyIf], a prefs-xml
 * value counts only while another preference says it's in use: an emulator can keep a custom folder's path
 * after switching back to its default one.
 */
@Serializable
data class SaveRootSource(
    val file: String,
    val format: SourceFormat,
    val key: String? = null,
    val onlyIf: PreferenceCondition? = null,
) {
    /** The save root the file's [text] names: a path or a document tree link, or null. */
    fun read(text: String): String? =
        when (format) {
            SourceFormat.TEXT -> text.lineSequence().firstOrNull()?.trim()
            SourceFormat.YAML_KEY -> yamlValue(text)
            SourceFormat.INI, SourceFormat.XML_LIST -> error("$format names game folders, not a save root")
            SourceFormat.PREFS_XML ->
                parse(text)?.let { prefs ->
                    prefs
                        .preference(requireNotNull(key) { "prefs-xml needs a key" })
                        ?.textContent
                        ?.takeIf { onlyIf == null || prefs.value(onlyIf.key) == onlyIf.value }
                }
        }?.ifEmpty { null }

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

    private fun parse(xml: String): Document? =
        try {
            val factory = DocumentBuilderFactory.newInstance()
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray()))
        } catch (_: SAXException) {
            null
        } catch (_: ParserConfigurationException) {
            null
        }
}

/** The preference [key] must hold [value]. */
@Serializable
data class PreferenceCondition(
    val key: String,
    val value: String,
)
