package io.github.theprismsystem.savehalla.core.definitions

import org.w3c.dom.Document
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.IOException
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

/**
 * An emulator's XML settings file, or null when it's empty. One that isn't XML, such as a file cut short,
 * throws: what it would say isn't the same as nothing set.
 */
internal object XmlText {
    private const val NO_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl"

    fun parse(text: String): Document? = if (text.isBlank()) null else document(text)

    private fun document(text: String): Document =
        try {
            val factory = DocumentBuilderFactory.newInstance()
            try {
                factory.setFeature(NO_DOCTYPE, true)
            } catch (_: ParserConfigurationException) {
                // Android's parser has no such switch.
            }
            val builder = factory.newDocumentBuilder()
            // Without a handler the parser prints each error to the console as well. DefaultHandler
            // throws fatal errors and ignores the rest, as the parser did, without printing.
            builder.setErrorHandler(DefaultHandler())
            builder.parse(ByteArrayInputStream(text.toByteArray()))
        } catch (e: SAXException) {
            throw IOException("A settings file isn't valid XML", e)
        }
}
