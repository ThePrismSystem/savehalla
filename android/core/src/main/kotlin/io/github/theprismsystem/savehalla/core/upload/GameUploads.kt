package io.github.theprismsystem.savehalla.core.upload

import io.github.theprismsystem.savehalla.core.romm.RommPlatform
import java.io.File

/** RomM's calls for sending it a game. Every call throws a RommException when it fails. */
interface GameUploads {
    suspend fun platforms(): List<RommPlatform>

    /**
     * Sends [GameUpload.file]. [progress] gets the bytes sent so far. False when RomM already has a file of that name
     * there, so nothing was sent.
     */
    suspend fun uploadGame(
        upload: GameUpload,
        progress: (Long) -> Unit,
    ): Boolean

    /** Asks RomM to scan [platformIds]. False when RomM didn't allow it or a scan is already running. */
    suspend fun scan(platformIds: List<Int>): Boolean
}

/**
 * A file for RomM's [platformId] folder, or with [romId] for that game's folder. It goes in chunks of
 * at most [chunkBytes].
 */
data class GameUpload(
    val platformId: Int,
    val file: File,
    val fileName: String = file.name,
    val romId: Int? = null,
    val chunkBytes: Int = DEFAULT_CHUNK_BYTES,
) {
    companion object {
        const val DEFAULT_CHUNK_BYTES = 8 * 1024 * 1024
    }
}
