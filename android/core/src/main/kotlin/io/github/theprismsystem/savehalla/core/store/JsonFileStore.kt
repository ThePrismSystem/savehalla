package io.github.theprismsystem.savehalla.core.store

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * One value kept as JSON in [file]. Writes go to a temporary file that is synced and renamed over
 * the old one, so a crash leaves the old value or the new one. A file that no longer parses is kept
 * beside it as `<name>.corrupt` and the default is used. [upgrade] brings a value written by an older
 * version up to date as it is read.
 */
class JsonFileStore<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val upgrade: (T) -> T = { it },
    private val default: () -> T,
) {
    private val lock = Any()

    fun read(): T =
        synchronized(lock) {
            if (!file.exists()) return default()
            try {
                upgrade(JSON.decodeFromString(serializer, file.readText()))
            } catch (_: SerializationException) {
                setAside()
            } catch (_: IllegalArgumentException) {
                setAside()
            }
        }

    fun write(value: T) {
        synchronized(lock) {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            FileOutputStream(temp).use { out ->
                out.write(JSON.encodeToString(serializer, value).toByteArray())
                out.fd.sync()
            }
            Files.move(
                temp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        }
    }

    /** Reads, changes and writes the value with no other update in between; returns the new value. */
    fun update(block: (T) -> T): T =
        synchronized(lock) {
            val next = block(read())
            write(next)
            next
        }

    private fun setAside(): T {
        Files.move(
            file.toPath(),
            File(file.parentFile, "${file.name}.corrupt").toPath(),
            StandardCopyOption.REPLACE_EXISTING,
        )
        return default()
    }

    private companion object {
        val JSON =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            }
    }
}
