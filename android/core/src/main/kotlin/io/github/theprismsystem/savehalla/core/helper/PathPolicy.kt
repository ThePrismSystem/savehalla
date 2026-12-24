package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.io.IOException

class PathRejected(
    path: String,
) : IOException("$path is outside the allowed folders")

/** A shared storage volume as apps see it ([fuse]) and the folder behind it that root reads ([backing]). */
data class Volume(
    val fuse: String,
    val backing: String,
    val ownerless: Boolean = false,
) {
    companion object {
        fun defaults(sdCards: List<String>): List<Volume> =
            listOf(Volume("/storage/emulated/0", "/data/media/0")) +
                sdCards.map { Volume("/storage/$it", "/mnt/media_rw/$it", ownerless = true) }
    }
}

/**
 * The folders the helper serves: each allowed package's private folder and its folder under
 * Android/data on every volume. A name that isn't a package name, such as "" or "..", allows
 * nothing. [rootPrefix] stands in for "/" in tests.
 */
class PathPolicy(
    packages: Set<String>,
    private val volumes: List<Volume>,
    private val rootPrefix: String = "",
) {
    private val allowed: List<File> =
        packages
            .filter(PackageNames::valid)
            .flatMap { pkg ->
                listOf("/data/data/$pkg", "/data/user/0/$pkg") + volumes.map { "${it.backing}/Android/data/$pkg" }
            }.map { File(rootPrefix + it).canonicalFile }

    /** Whether [file] (a path [check] returned) is on a volume that keeps no owners, such as an SD card. */
    fun ownerless(file: File): Boolean =
        volumes.any { volume ->
            val backing = File(rootPrefix + volume.backing).canonicalFile
            volume.ownerless && (file == backing || file.path.startsWith(backing.path + File.separator))
        }

    /** The allowed folder [file] (a path [check] returned) sits in. */
    fun rootOf(file: File): File = allowed.first { file == it || file.path.startsWith(it.path + File.separator) }

    /** The real file behind [path], with symlinks and `..` resolved, or [PathRejected] when it is outside. */
    fun check(path: String): File {
        if (!path.startsWith("/") || '\u0000' in path) throw PathRejected(path)
        val mapped =
            volumes.firstNotNullOfOrNull { volume ->
                when {
                    path == volume.fuse -> volume.backing
                    path.startsWith(volume.fuse + "/") -> volume.backing + path.removePrefix(volume.fuse)
                    else -> null
                }
            } ?: path
        val file = File(rootPrefix + mapped).canonicalFile
        if (allowed.none { file == it || file.path.startsWith(it.path + File.separator) }) throw PathRejected(path)
        return file
    }
}
