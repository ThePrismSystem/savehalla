package io.github.theprismsystem.savehalla.core.definitions

import org.w3c.dom.Document
import org.w3c.dom.Element

/** An Android shared preferences file's values by name: none for a missing or empty one. Text that isn't XML throws. */
internal class PrefsXml(
    text: String?,
) {
    private val values: Map<String, Element> = text?.let(XmlText::parse)?.let(::byName).orEmpty()

    /** A string's text, or the first value of a string set. */
    fun text(key: String): String? {
        val element = values[key] ?: return null
        val value =
            if (element.tagName == "set") {
                element.getElementsByTagName("string").item(0)?.textContent
            } else {
                element.textContent
            }
        return value?.trim()?.ifEmpty { null }
    }

    /** Every value of a string set. */
    fun texts(key: String): List<String> {
        val nodes = values[key]?.getElementsByTagName("string") ?: return emptyList()
        return (0 until nodes.length).map { nodes.item(it).textContent.trim() }.filter { it.isNotEmpty() }
    }

    fun flag(
        key: String,
        default: Boolean,
    ): Boolean = values[key]?.getAttribute("value")?.toBooleanStrictOrNull() ?: default

    /** A preference of any type: a string's text, or the `value` of a number or boolean. */
    fun value(key: String): String? =
        values[key]?.let { if (it.tagName == "string") it.textContent else it.getAttribute("value") }

    /** The strings whose names start with [prefix], by the rest of the name. */
    fun withPrefix(prefix: String): Map<String, String> =
        values
            .filter { (name, element) -> element.tagName == "string" && name.startsWith(prefix) }
            .map { (name, element) -> name.removePrefix(prefix) to element.textContent }
            .toMap()

    private fun byName(document: Document): Map<String, Element> {
        val nodes = document.documentElement.childNodes
        return (0 until nodes.length)
            .map(nodes::item)
            .filterIsInstance<Element>()
            .associateBy { it.getAttribute("name") }
    }
}
