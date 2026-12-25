package io.github.theprismsystem.savehalla.core.definitions

import org.w3c.dom.Document
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

/** An emulator's XML settings file, or null when it isn't XML. */
internal object XmlText {
    private const val NO_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl"

    fun parse(text: String): Document? =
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
        } catch (_: SAXException) {
            null
        } catch (_: ParserConfigurationException) {
            null
        }
}
