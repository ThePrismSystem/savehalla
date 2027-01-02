package io.github.theprismsystem.savehalla.core.sync

import java.io.File

/** [inner] as on Android's shared storage, where two names that differ only in letter case are one file. */
internal class FoldingAccess(
    private val inner: SaveRootAccess,
) : SaveRootAccess by inner {
    private suspend fun real(path: String): String {
        if (path.isEmpty() || inner.exists(path)) return path
        val folder = real(path.substringBeforeLast('/', ""))
        val name = path.substringAfterLast('/')
        val there = inner.entriesIn(folder.ifEmpty { "/" }).firstOrNull { it.path.equals(name, ignoreCase = true) }
        return "$folder/${there?.path ?: name}"
    }

    override suspend fun exists(path: String) = inner.exists(real(path))

    override suspend fun readText(path: String) = inner.readText(real(path))

    override suspend fun walk(
        root: String,
        maxDepth: Int,
    ) = inner.walk(real(root), maxDepth)

    override suspend fun copy(
        path: String,
        into: File,
    ) = inner.copy(real(path), into)

    override suspend fun sha256(path: String) = inner.sha256(real(path))

    override suspend fun write(
        path: String,
        from: File,
    ) = inner.write(real(path), from)

    override suspend fun remove(path: String) = inner.remove(real(path))
}
