package io.github.theprismsystem.savehalla.core.upload

import kotlinx.serialization.Serializable
import java.io.File

/**
 * The games sent to RomM, by path, the games RomM has no platform for, with their platform, and the games
 * whose last upload failed. [stopped] games were still being sent when their run ended, as when Android
 * stops a long one.
 */
@Serializable
data class UploadRecords(
    val games: Map<String, UploadRecord> = emptyMap(),
    val noPlatform: Map<String, String> = emptyMap(),
    val failed: Map<String, UploadFailure> = emptyMap(),
    val stopped: Set<String> = emptySet(),
)

/**
 * Why sending [fileName] failed, at the [size] and [mtimeMs] it had. [again] is false for an answer that
 * stays the same until the file changes.
 */
@Serializable
data class UploadFailure(
    val message: String,
    val fileName: String,
    val size: Long,
    val mtimeMs: Long,
    val again: Boolean,
) {
    /** Whether sending [file] would only fail the same way. */
    fun stands(file: File): Boolean =
        !again && file.name == fileName && file.length() == size && file.lastModified() == mtimeMs
}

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

    /** The last try failed for [reason]; [again] says whether SaveHalla keeps trying. */
    data class Failed(
        val reason: String,
        val again: Boolean,
    ) : UploadNote
}

/** The note for the game at [path], which RomM doesn't have. */
fun UploadRecords.noteFor(path: String): UploadNote? =
    noPlatform[path]?.let { UploadNote.NoPlatform(it) }
        ?: failed[path]?.let { UploadNote.Failed(it.message, it.again) }
        ?: UploadNote.WaitingForScan.takeIf { games[path]?.waitingForScan == true }
