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
    /** An allowed folder of [pkg] by the path it's asked for with, and its [real] place. A link there is refused. */
    private class Allowed(
        val pkg: String,
        val named: File,
        val real: File,
    )

    private val allowed: List<Allowed> =
        packages
            .filter(PackageNames::valid)
            .flatMap { pkg ->
                val folders =
                    listOf("/data/data/$pkg", "/data/user/0/$pkg") + volumes.map { "${it.backing}/Android/data/$pkg" }
                folders.map { File(rootPrefix + it) }.map { Allowed(pkg, it, it.behindParents()) }
            }

    /** Whether [file] (a path [check] returned) is on a volume that keeps no owners, such as an SD card. */
    fun ownerless(file: File): Boolean =
        volumes.any { volume ->
            val backing = File(rootPrefix + volume.backing).canonicalFile
            volume.ownerless && file.isIn(backing)
        }

    /** The allowed folder [file] (a path [check] returned) sits in. */
    fun rootOf(file: File): File = allowed.map { it.real }.first { file.isIn(it) }

    /**
     * The real file behind [path], with symlinks and `..` resolved. [PathRejected] when it is
     * outside, or when a link leads from one package's folder into another's.
     */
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
        val named = File(rootPrefix + mapped).normalize()
        val file = named.canonicalFile
        val owners = allowed.filter { named.isIn(it.named) || named.isIn(it.real) }.map { it.pkg }
        if (allowed.none { it.pkg in owners && file.isIn(it.real) }) throw PathRejected(path)
        return file
    }
}

/** This folder with the links above it resolved, such as /data/user/0. A link in its own place is not followed. */
private fun File.behindParents() = File(parentFile.canonicalFile, name)

private fun File.isIn(folder: File) = this == folder || path.startsWith(folder.path + File.separator)
