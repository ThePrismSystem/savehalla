package io.github.theprismsystem.savehalla.packed

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.definitions.PackedFiles
import io.github.theprismsystem.savehalla.core.definitions.PackedSaves
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import io.github.theprismsystem.savehalla.core.sync.Redirects
import io.github.theprismsystem.savehalla.files.TimedFileAccess
import java.io.File

/** Collects the saves of a layout that SaveHalla packs itself. */
class FolderCollector(
    private val saves: PackedSaves,
    private val access: TimedFileAccess,
) : SaveCollector {
    override fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult {
        val entries = PackedFolder(request, access).entries(saves.of(request.game))
        if (entries.isEmpty()) return CollectResult.NoSaves()
        FolderUnit.write(entries, into)
        val hash = FolderUnit.contentHash(entries)
        return CollectResult.Collected(
            "${request.game.saveId.replace('/', '_').lowercase()}.zip",
            hash,
            if (request.state?.decodeToString() == hash) SaveChange.UNCHANGED else SaveChange.CHANGED,
            hash.encodeToByteArray(),
        )
    }

    override fun cardIds(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): List<String> = emptyList()

    override fun subdirs(layout: String): List<String> = saves.folders
}

/** The save root of [request], with each file where it really is. */
internal class PackedFolder(
    private val request: CollectRequest,
    private val access: TimedFileAccess,
) {
    private val redirects = Redirects(request.redirects)

    fun real(path: String): String = redirects.real(request.saveRoot, path)

    private fun <T> at(
        path: String,
        call: TimedFileAccess.(String, String) -> T,
    ): T = real(path).let { access.call(it.substringBeforeLast('/'), it.substringAfterLast('/')) }

    /** The game's [files], read with their times. */
    fun entries(files: PackedFiles): List<FolderUnit.Entry> =
        files.among(request.listing).mapNotNull { path ->
            val bytes = at(path) { root, name -> read(root, name) } ?: return@mapNotNull null
            FolderUnit.Entry(checkNotNull(files.nameOf(path)), bytes, at(path) { root, name -> mtime(root, name) } ?: 0)
        }

    fun write(
        path: String,
        entry: FolderUnit.Entry,
    ) = at(path) { root, name -> write(root, name, entry.bytes, entry.mtimeMs) }

    fun remove(path: String) = at(path) { root, name -> remove(root, name) }

    /** Removes the folders [within] the layout's that had [files] and have nothing in them now. */
    fun removeEmpty(
        files: List<String>,
        within: List<String>,
    ) = files
        .flatMap { file -> generateSequence(file.parent()) { it.parent() } }
        .distinct()
        .filter { folder -> within.any { folder.startsWith("$it/", ignoreCase = true) } }
        .sortedByDescending { it.length }
        .forEach { folder ->
            at(folder) { root, name -> list(root, name)?.isEmpty() == true && remove(root, "$name/") }
        }

    private fun String.parent(): String? = substringBeforeLast('/', "").ifEmpty { null }
}
