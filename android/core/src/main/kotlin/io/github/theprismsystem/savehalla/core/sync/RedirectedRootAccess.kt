package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import java.io.File

/**
 * The save root as the layout expects it, with [redirects] read from the folders the player chose.
 * A walk shows a redirected folder where the layout looks for it, and leaves out what it replaces.
 */
class RedirectedRootAccess(
    private val inner: SaveRootAccess,
    private val root: String,
    private val redirects: Redirects,
) : SaveRootAccess by inner {
    private fun real(path: String): String {
        val relative = path.below(root)
        return if (relative == null) path else redirects.real(root, relative)
    }

    override fun realPath(path: String): String = inner.realPath(real(path))

    override suspend fun exists(path: String): Boolean = inner.exists(real(path))

    override suspend fun readText(path: String): String? = inner.readText(real(path))

    override suspend fun walk(
        root: String,
        maxDepth: Int,
    ): Walked? {
        val relative = root.below(this.root) ?: return inner.walk(root, maxDepth)
        val below = redirects.below(relative)
        val all = below.toSet()
        val tops = below.filter { sub -> sub.indices.none { sub[it] == '/' && sub.take(it) in all } }
        val walked = inner.walk(real(root), maxDepth)
        val own = walked?.entries?.filter { entry -> tops.none { entry.path == it || entry.path.startsWith("$it/") } }
        val moved = tops.map { moved(if (relative.isEmpty()) it else "$relative/$it", it, maxDepth) }
        val truncated = walked?.truncated == true || moved.any { it.truncated }
        return if (own == null && moved.all { it.entries.isEmpty() }) {
            null
        } else {
            Walked(own.orEmpty() + moved.flatMap { it.entries }, truncated)
        }
    }

    /** A redirected folder's entries, as [sub] below the walked folder. */
    private suspend fun moved(
        key: String,
        sub: String,
        maxDepth: Int,
    ): Walked {
        val depth = sub.count { it == '/' } + 1
        val folder = "$root/$key"
        val present = depth <= maxDepth && exists(folder)
        val file = if (present) inner.fileAt(real(folder)) else null
        return when {
            !present -> Walked(emptyList())
            file != null -> Walked(listOf(file.copy(path = sub)))
            else -> {
                val inside = if (maxDepth > depth) walk(folder, maxDepth - depth) else null
                val entries =
                    listOf(FileEntry(sub, isDirectory = true, size = 0, mtimeMs = 0)) +
                        inside?.entries.orEmpty().map { it.copy(path = "$sub/${it.path}") }
                Walked(entries, inside?.truncated == true)
            }
        }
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

/** [path] as its folder lists it when it's a file, such as a moved memory card. Null for a folder. */
internal suspend fun SaveRootAccess.fileAt(path: String): FileEntry? =
    if (walk(path, 1) != null) {
        null
    } else {
        walk(path.substringBeforeLast('/'), 1)?.entries?.firstOrNull {
            it.path == path.substringAfterLast('/') &&
                !it.isDirectory
        }
    }

/** This path relative to [root], or null when it is outside it. */
private fun String.below(root: String): String? =
    when {
        this == root -> ""
        startsWith("$root/") -> removePrefix("$root/")
        else -> null
    }

/** Where the folders of [target]'s saves went, its own settings counted. */
internal fun EmulatorRun.movedFor(target: GameTarget) =
    Redirects(target.game.identity?.let(::redirectsFor) ?: redirects)
