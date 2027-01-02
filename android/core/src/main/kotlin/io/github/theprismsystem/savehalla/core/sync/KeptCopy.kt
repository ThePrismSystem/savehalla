package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.store.forceNames
import io.github.theprismsystem.savehalla.core.store.forceToStorage
import io.github.theprismsystem.savehalla.core.store.readAtMost
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * One [folder] of [SafetyCopies]: the copied files and what they are. It also holds a note of each
 * file that the restore then writes. So putting the copies back also removes the files the restore
 * added.
 */
internal class KeptCopy(
    val folder: File,
) {
    /**
     * The [paths], relative to [root], copied for [game]. [moved] are the copied files from outside
     * [root]: the full path of each, by its name in the folder. [seals] say what each copy must hold.
     */
    @Serializable
    data class Manifest(
        val game: String,
        val root: String,
        val paths: List<String>,
        val moved: Map<String, String> = emptyMap(),
        val seals: Map<String, Seal> = emptyMap(),
    ) {
        /** The name of each copy in the folder, and the full path of the file it's of. */
        val origins: Map<String, String> get() = paths.associateWith { "$root/$it" } + moved

        /** Whether every copy it names is in its own folder. One changed by another app could name any file. */
        val staysInside: Boolean
            get() =
                (paths + moved.keys).all { name ->
                    name.split('/').none { it.isEmpty() || it == "." || it == ".." }
                }

        /** Whether it has the hash of each file. Those of the first versions have none. */
        val isSealed: Boolean get() = seals.keys.containsAll(origins.keys)
    }

    /** What a copied file held when it was made. */
    @Serializable
    data class Seal(
        val size: Long,
        val sha256: String,
    ) {
        companion object {
            fun of(file: File) = Seal(file.length(), FileHasher.sha256(file))
        }
    }

    /** Writes [manifest] in one step, so a stop partway leaves the one before it. */
    fun describe(manifest: Manifest) {
        val whole = File(folder, "$MANIFEST.tmp")
        whole.writeText(JSON.encodeToString(Manifest.serializer(), manifest))
        whole.forceToStorage()
        Files.move(whole.toPath(), File(folder, MANIFEST).toPath(), StandardCopyOption.REPLACE_EXISTING)
        folder.walkTopDown().filter { it.isDirectory }.forEach { it.forceNames() }
    }

    /** Copies the files at [origins], full paths, with [copy], and adds them to the manifest. */
    suspend fun add(
        origins: List<String>,
        copy: suspend (String, File) -> Unit,
    ) {
        var manifest = manifest()
        origins.forEach { origin ->
            val path = origin.removePrefix("${manifest.root}/").takeIf { it != origin }
            val name = path ?: "$MOVED/${manifest.moved.size}/${origin.substringAfterLast('/')}"
            val into = File(folder, name).also { it.parentFile.mkdirs() }
            copy(origin, into)
            into.forceToStorage()
            val seals = manifest.seals + (name to Seal.of(into))
            manifest =
                if (path != null) {
                    manifest.copy(paths = manifest.paths + path, seals = seals)
                } else {
                    manifest.copy(moved = manifest.moved + (name to origin), seals = seals)
                }
        }
        describe(manifest)
    }

    fun manifest(): Manifest {
        val text = File(folder, MANIFEST).readAtMost(MAX_MANIFEST)?.decodeToString()
        return try {
            JSON.decodeFromString(Manifest.serializer(), text ?: throw IOException("$folder has no usable manifest"))
        } catch (e: SerializationException) {
            throw IOException("The backup in $folder is damaged", e)
        }
    }

    /**
     * The manifest of a copy that holds the files it names, each as long as it was. [read] also compares
     * what's in them. Ask for that before a copy goes back over a save.
     */
    fun whole(read: Boolean = false): Manifest? =
        try {
            manifest().takeIf { manifest ->
                manifest.origins.keys.all { name ->
                    val file = File(folder, name)
                    val seal = manifest.seals[name]
                    val sized = file.isFile && (seal == null || file.length() == seal.size)
                    sized && (!read || seal == null || FileHasher.sha256(file) == seal.sha256)
                }
            }
        } catch (_: IOException) {
            null
        }

    /** Where each file was copied from. */
    fun origins(): List<String> = manifest().origins.values.toList()

    /**
     * Notes, before it happens, that a restore writes the file at [path]. [added] when there was none, and [isOthers]
     * when it is the save of another game alone.
     */
    fun noteWrite(
        path: String,
        added: Boolean,
        isOthers: Boolean = false,
    ) {
        val mark = if (added) ADDED else REPLACED
        val name = JSON.encodeToString(String.serializer(), path)
        val line = (if (isOthers) "$OTHERS$name\n" else "") + "$mark$name\n"
        val isFirst = !wrote
        FileOutputStream(File(folder, WRITES), true).use {
            it.write(line.toByteArray())
            it.fd.sync()
        }
        // Without the note, the save would count as not written to.
        if (isFirst) folder.forceNames()
    }

    /** Whether a restore got as far as writing a file. */
    val wrote: Boolean get() = File(folder, WRITES).isFile

    /**
     * Whether the restore stopped before its first write. Each write is noted before it happens, apart from those of the
     * first versions, whose copies have no hashes.
     */
    val isUnwritten: Boolean
        get() =
            try {
                !wrote && manifest().isSealed
            } catch (_: IOException) {
                false
            }

    /** The full paths of the files a restore wrote where there were none. */
    fun added(): List<String> = noted(folder, ADDED)

    /** The full paths of the files that are the save of another game alone, which the restore wrote to as well. */
    val others: Set<String> get() = noted(folder, OTHERS).toSet()

    /** Writes each file but those of [except] back where it was copied from, with [write]. */
    suspend fun putBack(
        except: Set<String> = emptySet(),
        write: suspend (String, File) -> Unit,
    ) {
        manifest().origins.filterValues { it !in except }.forEach { (name, origin) ->
            write(origin, File(folder, name))
        }
    }

    val isDescribed: Boolean get() = File(folder, MANIFEST).isFile

    /** When the manifest was last written, which is once the files are all there. */
    var madeAtMs: Long
        get() = File(folder, MANIFEST).lastModified()
        set(value) {
            File(folder, MANIFEST).setLastModified(value)
        }

    /** Tells this copy from any other: the manifest holds the hash of each file. */
    fun seal(): String = FileHasher.sha256(File(folder, MANIFEST))

    fun discard() {
        folder.deleteRecursively()
    }

    private companion object {
        const val MANIFEST = "manifest.json"
        const val MAX_MANIFEST = 16 * 1024 * 1024
        const val WRITES = "writes.txt"

        /** The folder for copies of files from outside the save root. */
        const val MOVED = "savehalla-moved"
        const val ADDED = "+"
        const val REPLACED = "="

        /** An earlier version passes over this line. */
        const val OTHERS = "~"

        /** A newer version can have added a field. */
        val JSON = Json { ignoreUnknownKeys = true }

        /** The paths noted with [mark] of the copy in [folder]. */
        fun noted(
            folder: File,
            mark: String,
        ): List<String> {
            val lines = File(folder, WRITES).takeIf { it.isFile }?.readLines().orEmpty()
            return lines
                .filter { it.startsWith(mark) }
                .mapNotNull { line ->
                    try {
                        JSON.decodeFromString(String.serializer(), line.removePrefix(mark))
                    } catch (_: SerializationException) {
                        // Cut off as the device went down, so before the write it was for.
                        null
                    }
                }.distinct()
        }
    }
}

/** Adds the hashes its manifest lacks. Only for a private copy, which no other app can have changed. */
internal fun KeptCopy.sealAll() {
    val manifest = manifest()
    if (manifest.isSealed) return
    val lacking = (manifest.origins.keys - manifest.seals.keys).associateWith { KeptCopy.Seal.of(File(folder, it)) }
    val madeAt = madeAtMs
    describe(manifest.copy(seals = manifest.seals + lacking))
    madeAtMs = madeAt
}
