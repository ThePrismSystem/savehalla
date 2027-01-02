package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.store.forceNames
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Where the files of the copy in [folder] really are, each by its full path as the layout has it. The settings that
 * say so are those of one emulator, and another one can have the same file.
 */
internal class CopyPlaces(
    private val folder: File,
) {
    private val file = File(folder, "places.txt")

    /** Adds [places], the real path of each file, and stores them before it returns. */
    fun note(places: Map<String, String>) {
        val isFirst = !file.isFile
        val lines = places.map { (path, real) -> Json.encodeToString(PLACE, listOf(path, real)) + "\n" }
        FileOutputStream(file, true).use {
            it.write(lines.joinToString("").toByteArray())
            it.fd.sync()
        }
        if (isFirst) folder.forceNames()
    }

    /** What was noted. Nothing for a copy of an earlier version. */
    fun read(): Map<String, String> =
        file
            .takeIf { it.isFile }
            ?.readLines()
            .orEmpty()
            .mapNotNull(::placeIn)
            .toMap()

    private fun placeIn(line: String): Pair<String, String>? =
        try {
            Json.decodeFromString(PLACE, line).let { (path, real) -> path to real }
        } catch (_: SerializationException) {
            // Cut off as the device went down, so before the write it was for.
            null
        }

    private companion object {
        val PLACE = ListSerializer(String.serializer())
    }
}

/**
 * Whether the restore stopped before its first write, so that the files are the player's own, whatever they hold now.
 * Each write is noted before it happens, apart from those of the first versions, whose copies have no hashes.
 */
internal val KeptCopy.isUntouched: Boolean
    get() =
        try {
            !wrote && LeftNote(folder).read() == null && manifest().isSealed
        } catch (_: IOException) {
            false
        }

/** The real path of each file that this copy still has to put back or remove. None before the first write. */
internal fun KeptCopy.realFiles(): Set<String> =
    try {
        val places = CopyPlaces(folder).read()
        val files = if (isUntouched) emptyList() else origins() + added()
        files.map { DocumentTree.real(places[it] ?: it) }.toSet()
    } catch (_: IOException) {
        emptySet()
    }

/**
 * [access] to the files of this copy where they were, without the settings of its emulator. Null when that isn't
 * known, or is a folder of an app, which goes with the app.
 */
internal fun KeptCopy.inPlace(access: SaveRootAccess): SaveRootAccess? {
    val places = CopyPlaces(folder).read()
    val root = whole()?.root
    return when {
        places.isEmpty() || places.values.any { it.startsWith("/data/") || "/Android/data/" in it } -> null
        // A damaged copy only has to be told of.
        root == null -> access
        else -> Redirects(places.mapKeys { (path, _) -> path.removePrefix("$root/") }).over(access, root)
    }
}
