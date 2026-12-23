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
}

/** A file of the emulator's ([file] is a [PathTemplate]) that names its save root. */
@Serializable
data class SaveRootSource(
    val file: String,
    val format: SourceFormat,
    val key: String? = null,
) {
    /** The save root the file's [text] names: a path or a document tree link, or null. */
    fun read(text: String): String? =
        when (format) {
            SourceFormat.TEXT -> text.lineSequence().firstOrNull()?.trim()
            SourceFormat.PREFS_XML -> preference(text, requireNotNull(key) { "prefs-xml needs a key" })
        }?.ifEmpty { null }

    private fun preference(
        xml: String,
        name: String,
    ): String? {
        val strings = parse(xml)?.getElementsByTagName("string") ?: return null
        return (0 until strings.length)
            .map { strings.item(it) as Element }
            .firstOrNull { it.getAttribute("name") == name }
            ?.textContent
    }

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
