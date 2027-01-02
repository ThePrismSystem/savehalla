package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import java.io.File

/** Reading and writing an emulator's save root: through the root helper, or directly for shared storage. */
interface SaveRootAccess {
    /** Where [path] really is, when settings of the emulator move it out of the save root. */
    fun realPath(path: String): String = path

    suspend fun exists(path: String): Boolean

    suspend fun readText(path: String): String?

    /**
     * Entries below [root], relative to it, at most [maxDepth] levels down, and whether the list
     * stops short. Null when [root] isn't a folder.
     */
    suspend fun walk(
        root: String,
        maxDepth: Int,
    ): Walked?

    suspend fun copy(
        path: String,
        into: File,
    )

    suspend fun sha256(path: String): String

    /** Puts [from]'s bytes at [path] whole, making its folders as needed. */
    suspend fun write(
        path: String,
        from: File,
    )

    suspend fun remove(path: String)

    /** The folders of the SD cards that are in, the one Android lists first leading. */
    suspend fun cards(): List<String> = emptyList()

    /** The folders the player gave [pkg] access to, or null when that isn't known. */
    suspend fun grants(pkg: String): FolderGrants? = null
}

/** What is in [folder], at most [depth] levels down. None when it isn't a folder. */
internal suspend fun SaveRootAccess.entriesIn(
    folder: String,
    depth: Int = 1,
): List<FileEntry> = walk(folder, depth)?.entries.orEmpty()
