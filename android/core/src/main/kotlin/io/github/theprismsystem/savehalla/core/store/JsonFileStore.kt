package io.github.theprismsystem.savehalla.core.store

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime

/**
 * One value kept as JSON in [file], with a copy of the last good write as `<name>.bak`. Writes go
 * to a temporary file that is synced and renamed over the old one. So a crash leaves the old value
 * or the new one.
 *
 * A file that no longer parses is kept beside it as `<name>.corrupt` and the backup takes its
 * place. With no usable backup the default is used and [onReset] hears of it. A value a newer
 * version wrote, such as an enum constant this one doesn't know, falls back to that field's
 * default. In a map it has no default, so a map with such values needs [KnownEntries].
 *
 * [upgrade] brings a value written by an older version up to date as it is read. Every field added
 * to a stored class needs a default, or files from before it reset. StoredFilesTest reads those of
 * each release.
 */
class JsonFileStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val upgrade: (T) -> T = { it },
    private val onReset: (File) -> Unit = {},
    /** Told after each write. */
    private val onWrite: () -> Unit = {},
    private val default: () -> T,
) {
    private val lock = Any()

    private val backup = File(file.parentFile, "${file.name}.bak")

    /** The value last read or written, with the file it's in, so a store asked every few seconds isn't parsed again. */
    private var known: Pair<Stamp, T>? = null

    /** Tells one version of a file from the next: each write makes a new file. */
    private data class Stamp(
        val key: Any?,
        val modified: FileTime,
        val size: Long,
    )

    fun read(): T =
        synchronized(lock) {
            val kept = known
            if (kept != null && kept.first == stamp()) kept.second else load().also(::keep)
        }

    private fun load(): T =
        when {
            file.exists() -> decoded(file) ?: recovered()
            // A crash while a damaged file was being replaced leaves only the backup.
            backup.exists() -> fromBackup()
            else -> default()
        }

    private fun keep(value: T) {
        known = stamp()?.let { it to value }
    }

    private fun stamp(): Stamp? =
        try {
            val read = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
            Stamp(read.fileKey(), read.lastModifiedTime(), read.size())
        } catch (_: IOException) {
            null
        }

    fun write(value: T) {
        synchronized(lock) {
            file.parentFile?.mkdirs()
            val bytes = JSON.encodeToString(serializer, value).toByteArray()
            file.replaceWith(bytes)
            backup.replaceWith(bytes)
            keep(value)
        }
        onWrite()
    }

    /**
     * Reads, changes and writes the value with no other update in between. Returns the new value. One that changes
     * nothing writes nothing, and [onWrite] doesn't hear of it.
     */
    fun update(block: (T) -> T): T =
        synchronized(lock) {
            val now = read()
            block(now).also { if (it != now) write(it) }
        }

    private fun decoded(from: File): T? = decode(serializer, from.readText(), upgrade)

    /** Sets the damaged file aside and puts the backup in its place, or reports the reset to the default. */
    private fun recovered(): T {
        Files.move(
            file.toPath(),
            File(file.parentFile, "${file.name}.corrupt").toPath(),
            StandardCopyOption.REPLACE_EXISTING,
        )
        return fromBackup()
    }

    private fun fromBackup(): T {
        val saved = backup.takeIf { it.exists() }?.let(::decoded)
        return if (saved != null) {
            saved.also(::write)
        } else {
            onReset(file)
            // Kept at once, or every read until the next change would be a reset again.
            default().also(::write)
        }
    }

    companion object {
        private val JSON =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                coerceInputValues = true
            }

        /** The value in [text], read as a store does. Null when it doesn't parse. */
        internal fun <T> decode(
            serializer: KSerializer<T>,
            text: String,
            upgrade: (T) -> T = { it },
        ): T? =
            try {
                upgrade(JSON.decodeFromString(serializer, text))
            } catch (_: IllegalArgumentException) {
                // Also a SerializationException, which extends it.
                null
            }
    }
}

/** Puts [bytes] in this file in one step, so a crash leaves the old content or the new. */
internal fun File.replaceWith(bytes: ByteArray) {
    val temp = File(parentFile, "$name.tmp")
    FileOutputStream(temp).use { out ->
        out.write(bytes)
        out.fd.sync()
    }
    Files.move(temp.toPath(), toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}
