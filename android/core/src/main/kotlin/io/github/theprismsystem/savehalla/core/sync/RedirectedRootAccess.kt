package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import java.io.File

/**
 * The save root as the layout expects it, with [redirects] read from the folders the player picked.
 * A walk shows a redirected folder where the layout looks for it, and leaves out what it replaces.
 */
class RedirectedRootAccess(
    private val inner: SaveRootAccess,
    private val root: String,
    private val redirects: Redirects,
) : SaveRootAccess {
    private fun relativeOf(path: String): String? =
        when {
            path == root -> ""
            path.startsWith("$root/") -> path.removePrefix("$root/")
            else -> null
        }

    private fun real(path: String): String {
        val relative = relativeOf(path)
        return if (relative == null) path else redirects.real(root, relative)
    }

    override suspend fun exists(path: String): Boolean = inner.exists(real(path))

    override suspend fun readText(path: String): String? = inner.readText(real(path))

    override suspend fun walk(
        root: String,
        maxDepth: Int,
    ): List<FileEntry>? {
        val relative = relativeOf(root) ?: return inner.walk(root, maxDepth)
        val below = redirects.below(relative)
        val tops = below.filter { sub -> below.none { sub.startsWith("$it/") } }
        val own =
            inner.walk(real(root), maxDepth)?.filter { entry ->
                tops.none { entry.path == it || entry.path.startsWith("$it/") }
            }
        val moved = tops.flatMap { moved(if (relative.isEmpty()) it else "$relative/$it", it, maxDepth) }
        return if (own == null && moved.isEmpty()) null else own.orEmpty() + moved
    }

    /** A redirected folder's entries, as [sub] below the walked folder. */
    private suspend fun moved(
        key: String,
        sub: String,
        maxDepth: Int,
    ): List<FileEntry> {
        val depth = sub.count { it == '/' } + 1
        val folder = "$root/$key"
        if (depth > maxDepth || !exists(folder)) return emptyList()
        val inside = if (maxDepth > depth) walk(folder, maxDepth - depth).orEmpty() else emptyList()
        return listOf(FileEntry(sub, isDirectory = true, size = 0, mtimeMs = 0)) +
            inside.map { it.copy(path = "$sub/${it.path}") }
    }

    override suspend fun copy(
        path: String,
        into: File,
    ) = inner.copy(real(path), into)

    override suspend fun sha256(path: String): String = inner.sha256(real(path))

    override suspend fun write(
        path: String,
        from: File,
    ) = inner.write(real(path), from)

    override suspend fun remove(path: String) = inner.remove(real(path))
}
