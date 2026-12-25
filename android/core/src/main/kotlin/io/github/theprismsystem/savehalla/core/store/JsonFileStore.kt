package io.github.theprismsystem.savehalla.core.store

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * One value kept as JSON in [file], with a copy of the last good write as `<name>.bak`. Writes go to
 * a temporary file that is synced and renamed over the old one, so a crash leaves the old value or
 * the new one. A file that no longer parses is kept beside it as `<name>.corrupt` and the backup takes
 * its place; with no usable backup the default is used and [onReset] hears of it. A value a newer
 * version wrote, such as an enum constant this one doesn't know, falls back to that field's default.
 * [upgrade] brings a value written by an older version up to date as it is read. Every field added to a
 * stored class needs a default, or files from before it reset; StoredFilesTest reads those of each release.
 */
class JsonFileStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val upgrade: (T) -> T = { it },
    private val onReset: (File) -> Unit = {},
    private val default: () -> T,
) {
    private val lock = Any()

    private val backup = File(file.parentFile, "${file.name}.bak")

    fun read(): T =
        synchronized(lock) {
            when {
                file.exists() -> decoded(file) ?: recovered()
                // A crash while a damaged file was being replaced leaves only the backup.
                backup.exists() -> fromBackup()
                else -> default()
            }
        }

    fun write(value: T) {
        synchronized(lock) {
            file.parentFile?.mkdirs()
            val bytes = JSON.encodeToString(serializer, value).toByteArray()
            replace(file, bytes)
            replace(backup, bytes)
        }
    }

    /** Reads, changes and writes the value with no other update in between; returns the new value. */
    fun update(block: (T) -> T): T =
        synchronized(lock) {
            val next = block(read())
            write(next)
            next
        }

    private fun decoded(from: File): T? =
        try {
            upgrade(JSON.decodeFromString(serializer, from.readText()))
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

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
            default()
        }
    }

    private fun replace(
        target: File,
        bytes: ByteArray,
    ) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(temp).use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        Files.move(
            temp.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    }

    private companion object {
        val JSON =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                coerceInputValues = true
            }
    }
}
