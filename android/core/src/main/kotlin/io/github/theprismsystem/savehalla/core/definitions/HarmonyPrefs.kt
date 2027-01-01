package io.github.theprismsystem.savehalla.core.definitions

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import java.util.zip.Adler32

/**
 * An app's settings as the Harmony library keeps them in a folder: [DATA] is a JSON file, and [LOG] has the changes
 * that aren't in it yet.
 */
object HarmonyPrefs {
    const val DATA = "prefs.data"
    const val LOG = "prefs.transaction.data"

    /** What [key] holds by the text of [DATA] and that of [LOG], as [PreferencesDataStore.decode] gives them. */
    fun value(
        data: String?,
        log: String?,
        key: String,
    ): String? {
        // The file is empty until the first changes move to it.
        var value = data?.ifEmpty { null }?.let { valueIn(it, key) }
        changes(log.orEmpty().toByteArray(Charsets.ISO_8859_1)).forEach { change ->
            if (change.clears) value = null
            if (key in change.values) value = change.values[key]
        }
        return value
    }

    private fun valueIn(
        data: String,
        key: String,
    ): String? =
        try {
            ((Json.parseToJsonElement(data) as? JsonObject)?.get("data") as? JsonArray)
                .orEmpty()
                .filterIsInstance<JsonObject>()
                .lastOrNull { (it["key"] as? JsonPrimitive)?.contentOrNull == key }
                ?.let { (it["value"] as? JsonPrimitive)?.contentOrNull }
        } catch (e: SerializationException) {
            throw IOException("An emulator's settings can't be read", e)
        }

    /** The settings that a change sets, null for one it removes. It can remove all earlier ones first. */
    private class Change(
        val clears: Boolean,
        val values: Map<String, String?>,
    )

    /** The changes in [log]. Harmony itself leaves out a damaged one and all after it. */
    private fun changes(log: ByteArray): List<Change> =
        buildList {
            val bytes = ByteArrayInputStream(log)
            try {
                while (bytes.available() > 0) {
                    val start = log.size - bytes.available()
                    val change = DataInputStream(bytes).change()
                    val sum = Adler32().apply { update(log, start, log.size - bytes.available() - start) }.value
                    if (DataInputStream(bytes).readLong() != sum) break
                    add(change)
                }
            } catch (_: IOException) {
                // The changes before the damage count.
            }
        }

    private fun DataInputStream.change(): Change {
        if (readByte().toInt() != VERSION) throw IOException("Unknown version")
        skipFully(ID)
        val clears = readBoolean()
        skipFully(Long.SIZE_BYTES)
        val values = mutableMapOf<String, String?>()
        while (readBoolean()) {
            val key = text()
            val value = value()
            values[key] = value.takeIf { readByte().toInt() == SETS }
        }
        return Change(clears, values)
    }

    /** A value of any type as text. That of a set isn't needed, and is null as one that isn't there is. */
    private fun DataInputStream.value(): String? =
        when (readByte().toInt()) {
            INT -> readInt().toString()
            LONG -> readLong().toString()
            FLOAT -> readFloat().toString()
            BOOLEAN -> readBoolean().toString()
            STRING -> text()
            SET -> null.also { repeat(readInt()) { text() } }
            else -> null
        }

    private fun DataInputStream.text(): String {
        val size = readInt()
        if (size !in 0..available()) throw IOException("The log ends early")
        return ByteArray(size).also(::readFully).decodeToString()
    }

    private fun DataInputStream.skipFully(count: Int) = readFully(ByteArray(count))

    private const val VERSION = 126
    private const val ID = 16
    private const val SETS = 0
    private const val INT = 0
    private const val LONG = 1
    private const val FLOAT = 2
    private const val BOOLEAN = 3
    private const val STRING = 4
    private const val SET = 5
}
