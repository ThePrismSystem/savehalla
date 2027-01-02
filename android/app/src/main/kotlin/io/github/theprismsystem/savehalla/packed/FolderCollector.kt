package io.github.theprismsystem.savehalla.packed

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.definitions.PackedFiles
import io.github.theprismsystem.savehalla.core.definitions.PackedSaves
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import io.github.theprismsystem.savehalla.core.sync.Redirects
import io.github.theprismsystem.savehalla.files.TimedFileAccess
import io.github.theprismsystem.savehalla.files.stream
import java.io.File
import java.io.IOException

/** Collects the saves of a layout that SaveHalla packs itself. [access] chooses how to reach each file. */
class FolderCollector(
    private val saves: PackedSaves,
    private val access: (path: String) -> TimedFileAccess,
) : SaveCollector {
    override fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult =
        try {
            val entries = PackedFolder(request, access).entries(saves.of(request.game))
            if (entries.isEmpty()) CollectResult.NoSaves() else collected(request, FolderUnit.write(entries, into))
        } catch (e: HelperUnavailable) {
            throw e
        } catch (e: IOException) {
            // One file that can't be read is no reason to leave the other games.
            CollectResult.Refused(Refusal.Io(e.message))
        }

    private fun collected(
        request: CollectRequest,
        hash: String,
    ) = CollectResult.Collected(
        "${request.game.saveId.replace('/', '_').lowercase()}.zip",
        hash,
        if (request.state?.decodeToString() == hash) SaveChange.UNCHANGED else SaveChange.CHANGED,
        hash.encodeToByteArray(),
    )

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
    private val access: (path: String) -> TimedFileAccess,
) {
    private val redirects = Redirects(request.redirects)

    fun real(path: String): String = redirects.real(request.saveRoot, path)

    private fun <T> at(
        path: String,
        call: TimedFileAccess.(String, String) -> T,
    ): T = real(path).let { access(it).call(it.substringBeforeLast('/'), it.substringAfterLast('/')) }

    /** The game's [files], with their times. Each is read when it's needed. A save without one of them isn't whole. */
    fun entries(files: PackedFiles): List<FolderUnit.Entry> =
        files.among(request.listing).map { entry(files, it) ?: throw IOException("$it is gone") }

    /** As [entries], without the files that are gone since the listing. */
    fun entriesLeft(files: PackedFiles): List<FolderUnit.Entry> =
        files.among(request.listing).mapNotNull { entry(files, it) }

    private fun entry(
        files: PackedFiles,
        path: String,
    ): FolderUnit.Entry? =
        at(path) { root, name -> mtime(root, name) }?.let { time ->
            FolderUnit.Entry(checkNotNull(files.nameOf(path)), time) {
                at(path) { root, name -> open(root, name) }?.stream() ?: throw IOException("$path is gone")
            }
        }

    fun write(
        path: String,
        entry: FolderUnit.Entry,
    ) = at(path) { root, name -> entry.open().use { write(root, name, it, entry.mtimeMs) } }

    /** Plain access doesn't throw when it can't, and a file left behind would be part of the restored save. */
    fun remove(path: String) =
        at(path) { root, name ->
            if (!remove(root, name) && mtime(root, name) != null) throw IOException("$path can't be removed")
        }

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
