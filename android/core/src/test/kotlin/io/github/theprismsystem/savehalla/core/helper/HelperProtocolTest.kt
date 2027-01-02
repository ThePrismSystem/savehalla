package io.github.theprismsystem.savehalla.core.helper

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.elementDescriptors
import kotlinx.serialization.descriptors.elementNames
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * An app and a helper of one protocol version must read each other's messages. So a message that changes needs a
 * new [HelperProtocol.VERSION], and then a new file with the messages of that version.
 */
@OptIn(ExperimentalSerializationApi::class)
class HelperProtocolTest {
    private fun shape(
        type: SerialDescriptor,
        seen: MutableMap<String, String>,
    ): String {
        val name = type.serialName.removePrefix("io.github.theprismsystem.savehalla.core.helper.")
        val parts = type.elementNames.zip(type.elementDescriptors)
        when {
            type.kind == SerialKind.ENUM -> seen[name] = parts.joinToString(" | ") { it.first }
            type.kind is PolymorphicKind -> Unit
            parts.isEmpty() || name in seen -> Unit
            name.startsWith("kotlin.") -> return "$name<${parts.joinToString { shape(it.second, seen) }}>"
            else -> {
                seen[name] = ""
                seen[name] = parts.joinToString { (part, of) -> "$part: ${shape(of, seen)}" }
            }
        }
        return name
    }

    private fun messages(of: SerialDescriptor): String {
        val seen = sortedMapOf<String, String>()
        of.getElementDescriptor(1).elementDescriptors.forEach { shape(it, seen) }
        return seen.entries.joinToString("\n") { (name, shape) -> "$name($shape)" }
    }

    @Test
    fun theMessagesAreThoseOfTheVersion() {
        val now =
            listOf("Requests" to HelperRequest.serializer(), "Responses" to HelperResponse.serializer())
                .joinToString("\n\n", postfix = "\n") { (title, type) -> "$title\n${messages(type.descriptor)}" }
        val file = "/helper/protocol-${HelperProtocol.VERSION}.txt"
        val noted = javaClass.getResource(file)?.readText()
        assertEquals(noted, now, "A message changed. Raise HelperProtocol.VERSION, then write this to $file.")
    }
}
