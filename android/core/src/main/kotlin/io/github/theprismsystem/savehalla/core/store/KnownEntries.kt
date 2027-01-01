package io.github.theprismsystem.savehalla.core.store

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

/**
 * A stored map without the entries whose value this version doesn't know, such as an enum constant that a newer one
 * added. Without this, one such entry would reset the whole file.
 */
abstract class KnownEntries<K, V>(
    map: KSerializer<Map<K, V>>,
    private val isKnown: (JsonElement) -> Boolean,
) : JsonTransformingSerializer<Map<K, V>>(map) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonObject) JsonObject(element.filterValues(isKnown)) else element
}

/** Whether this is the stored name of a constant of the enum that [serializer] is for. */
internal fun JsonElement?.isNameIn(serializer: KSerializer<out Enum<*>>): Boolean =
    (this as? JsonPrimitive)?.content in
        serializer.descriptor.let { names -> List(names.elementsCount, names::getElementName) }
