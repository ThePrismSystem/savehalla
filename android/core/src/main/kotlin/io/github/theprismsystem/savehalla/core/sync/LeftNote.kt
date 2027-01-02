package io.github.theprismsystem.savehalla.core.sync

import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/** What a stopped restore left in each file, by its full path, kept beside the copy in [folder]. */
internal class LeftNote(
    private val folder: File,
) {
    private val file = File(folder, "left.json")

    /** The hash of each file, null for one that is gone. Null without a note that reads. */
    fun read(): Map<String, String?>? =
        file.takeIf { it.isFile }?.let { note ->
            try {
                Json.decodeFromString(HASHES, note.readText())
            } catch (_: SerializationException) {
                null
            }
        }

    /** Writes the note in one step. */
    fun write(left: Map<String, String?>) {
        val whole = File(folder, "${file.name}.tmp")
        whole.writeText(Json.encodeToString(HASHES, left))
        if (!whole.renameTo(file)) throw IOException("Couldn't write $file")
    }

    fun delete() {
        file.delete()
    }

    private companion object {
        val HASHES = MapSerializer(String.serializer(), String.serializer().nullable)
    }
}
