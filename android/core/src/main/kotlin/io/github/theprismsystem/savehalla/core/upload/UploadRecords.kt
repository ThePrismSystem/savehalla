package io.github.theprismsystem.savehalla.core.upload

import io.github.theprismsystem.savehalla.core.romm.CatalogRom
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
    /** The playlists that the last run left out. */
    val playlists: Set<String> = emptySet(),
) {
    /**
     * The game RomM made of [record]'s file, among those [there]. RomM names it after the file until the first track
     * arrives, then after the file without its ending. Two files sent under one name can't be told apart by it.
     */
    fun gameOf(
        record: UploadRecord,
        there: List<CatalogRom>,
    ): CatalogRom? {
        val isOnlyOne = games.values.count { it.platformId == record.platformId && it.fileName == record.fileName } == 1
        val folder = record.fileName.substringBeforeLast('.')
        return there.firstOrNull { it.id == record.romId }
            ?: there.firstOrNull { it.fsName == record.fileName && (isOnlyOne || record.rest.isEmpty()) }
            ?: there.singleOrNull { it.fsName == folder && record.size in it.sizes && isOnlyOne }
    }
}

/**
 * Why sending [fileName] failed, at the [size] and [mtimeMs] it had. [again] is false for an answer that
 * stays the same until the file changes. [mayBeThere] says that RomM can have got the file though its answer didn't
 * arrive.
 */
@Serializable
data class UploadFailure(
    val message: String,
    val fileName: String,
    val size: Long,
    val mtimeMs: Long,
    val again: Boolean,
    val mayBeThere: Boolean = false,
) {
    /** Whether sending [file] would only fail the same way. */
    fun stands(file: File): Boolean =
        !again && file.name == fileName && file.length() == size && file.lastModified() == mtimeMs
}

/**
 * A game file sent as [fileName] to RomM's [platformId], at the [size] and [mtimeMs] it had then.
 * [rest] are the files that follow once RomM has made a game of it, and [waitingForScan] says RomM
 * didn't scan for it when asked. [romId] is that game once it's known: RomM renames it when the first of the [rest]
 * arrives. [stalled] counts the runs in a row in which none of the [rest] could go.
 */
@Serializable
data class UploadRecord(
    val size: Long,
    val mtimeMs: Long,
    val platformId: Int,
    val fileName: String,
    val rest: List<String> = emptyList(),
    val waitingForScan: Boolean = false,
    val romId: Int? = null,
    val stalled: Int = 0,
)

/** Why a game RomM lacks isn't in RomM yet, though uploads are on. */
sealed interface UploadNote {
    /** Sent. RomM adds it at its next library scan. */
    data object WaitingForScan : UploadNote

    /** RomM has no [platform], so the game can't go there. */
    data class NoPlatform(
        val platform: String,
    ) : UploadNote

    /** A playlist, which SaveHalla doesn't send. */
    data object Playlist : UploadNote

    /** The last try failed for [reason]. [again] says whether SaveHalla keeps trying. */
    data class Failed(
        val reason: String,
        val again: Boolean,
    ) : UploadNote
}

/** The note for the game at [path], which RomM doesn't have. */
fun UploadRecords.noteFor(path: String): UploadNote? =
    noPlatform[path]?.let { UploadNote.NoPlatform(it) }
        ?: failed[path]?.let { UploadNote.Failed(it.message, it.again) }
        ?: UploadNote.Playlist.takeIf { path in playlists }
        ?: UploadNote.WaitingForScan.takeIf { games[path]?.waitingForScan == true }
