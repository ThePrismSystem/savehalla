package io.github.theprismsystem.savehalla.core.definitions

import org.w3c.dom.Document
import org.xml.sax.SAXException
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
            factory.newDocumentBuilder().parse(ByteArrayInputStream(text.toByteArray()))
        } catch (_: SAXException) {
            null
        } catch (_: ParserConfigurationException) {
            null
        }
}
