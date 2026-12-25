package io.github.theprismsystem.savehalla.core.definitions

import org.w3c.dom.Document
import org.xml.sax.ErrorHandler
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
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
            // The parser reports each error to the console before throwing it; only the throw is wanted.
            builder.setErrorHandler(Quiet)
            builder.parse(ByteArrayInputStream(text.toByteArray()))
        } catch (_: SAXException) {
            null
        } catch (_: ParserConfigurationException) {
            null
        }

    private object Quiet : ErrorHandler {
        override fun warning(exception: SAXParseException) = Unit

        override fun error(exception: SAXParseException): Unit = throw exception

        override fun fatalError(exception: SAXParseException): Unit = throw exception
    }
}
