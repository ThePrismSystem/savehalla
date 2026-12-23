package io.github.theprismsystem.savehalla.core.upload

import kotlinx.serialization.Serializable

/** The games sent to RomM, by path, and the games RomM has no platform for, with their platform. */
@Serializable
data class UploadRecords(
    val games: Map<String, UploadRecord> = emptyMap(),
    val noPlatform: Map<String, String> = emptyMap(),
)

/**
 * A game file sent as [fileName] to RomM's [platformId], at the [size] and [mtimeMs] it had then.
 * [rest] are the files that follow once RomM has made a game of it, and [waitingForScan] says RomM
 * didn't scan for it when asked.
 */
@Serializable
data class UploadRecord(
    val size: Long,
    val mtimeMs: Long,
    val platformId: Int,
    val fileName: String,
    val rest: List<String> = emptyList(),
    val waitingForScan: Boolean = false,
)

/** Why a game RomM lacks isn't in RomM yet, though uploads are on. */
sealed interface UploadNote {
    /** Sent; RomM adds it at its next library scan. */
    data object WaitingForScan : UploadNote

    /** RomM has no [platform], so the game can't go there. */
    data class NoPlatform(
        val platform: String,
    ) : UploadNote
}

/** The note for the game at [path], which RomM doesn't have. */
fun UploadRecords.noteFor(path: String): UploadNote? =
    noPlatform[path]?.let { UploadNote.NoPlatform(it) }
        ?: UploadNote.WaitingForScan.takeIf { games[path]?.waitingForScan == true }
