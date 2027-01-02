package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.backup.holdSave
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.store.KnownEntries
import io.github.theprismsystem.savehalla.core.store.isNameIn
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject

/**
 * A save, or a state when [statePath] is set, that changed on the device and in RomM since they
 * last matched. What RomM has is as the last list showed it. A refused upload knows nothing of it.
 */
@Serializable
data class Conflict(
    val path: String,
    val romId: Int,
    val pkg: String,
    /** The state's slot, for showing. [statePath] says which state it is. */
    val slot: Int? = null,
    val remoteId: Int? = null,
    val remoteUpdatedAt: String? = null,
    val remoteDevice: String? = null,
    val localChangedAtMs: Long? = null,
    /** The name of the device RomM's copy came from, where RomM gave one. */
    val remoteDeviceName: String? = null,
    /** The device's files as they were when the conflict was found, by path below the save root. */
    val local: Map<String, FileEntry> = emptyMap(),
    /** The state's file below the save root, or null for a save. */
    val statePath: String? = null,
    /** When RomM's copy was last played, and in which emulator, where its upload said so. */
    val remotePlayedAtMs: Long? = null,
    val remoteEmulator: String? = null,
    /** Whether sigil finds no save in [local], which can still hold one that it can't read. */
    val isUnread: Boolean = false,
) {
    val key: ConflictKey get() = ConflictKey(GameKey(pkg, path), statePath)

    /**
     * Whether SaveHalla has seen RomM's side: a list showed it. A save upload RomM refused hasn't, until
     * the next list fills it in.
     */
    val rommSideKnown: Boolean get() = remoteId != null

    fun withRemote(
        id: Int,
        updatedAt: String,
        device: String?,
        deviceName: String? = null,
    ) = copy(remoteId = id, remoteUpdatedAt = updatedAt, remoteDevice = device, remoteDeviceName = deviceName)

    /** This conflict with RomM's side being [save]. */
    fun withRemote(save: RommSave) =
        withRemote(save.id, save.updatedAt, save.originDeviceId, save.originDeviceName)
            .copy(remotePlayedAtMs = save.played?.atMs, remoteEmulator = save.played?.emulator)

    /** This conflict with RomM's side being [state]. RomM doesn't name a state's device. */
    fun withRemote(state: RommState) = withRemote(state.id, state.updatedAt, state.originDeviceId)
}

// Stored in records.json by these names: renaming a constant keeps its @SerialName.
@Serializable
enum class Choice {
    @SerialName("KEEP_ROMM")
    KEEP_ROMM,

    @SerialName("KEEP_DEVICE")
    KEEP_DEVICE,
}

/** The player's [choice], with the device's files and RomM's copy as they were when they made it. */
@Serializable
data class Answer(
    val choice: Choice,
    val local: Map<String, FileEntry> = emptyMap(),
    val remoteId: Int? = null,
    val remoteUpdatedAt: String? = null,
    /** As [Conflict.isUnread]. */
    val isUnread: Boolean = false,
) {
    /**
     * Whether the choice still stands with [files] on the device and RomM's copy [id], from
     * [updatedAt]. A newer copy in RomM is one the player hasn't weighed. So is a device save that
     * changed since, unless it's the one they're keeping and it can be read: a game whose files hold no save that
     * can be read can write its first one.
     */
    fun holdsFor(
        files: Map<String, FileEntry>,
        id: Int?,
        updatedAt: String?,
    ): Boolean {
        val sameRemote = id == remoteId && updatedAt == remoteUpdatedAt
        val sameFiles = SaveSnapshot(files).changedSince(SaveSnapshot(local)).isEmpty()
        return sameRemote &&
            when (choice) {
                Choice.KEEP_DEVICE -> files.holdSave() && (!isUnread || sameFiles)
                Choice.KEEP_ROMM -> id != null && sameFiles
            }
    }
}

/** An emulator on this device, by its package, that made a save in RomM, and when the game last wrote it. */
data class PlayedHere(
    val pkg: String,
    val atMs: Long,
)

/** The games, by path, whose save in [pkg] the player is asked about, or has answered for. */
internal fun SyncRecords.askedAbout(pkg: String): Set<String> =
    (conflicts.keys + answers.keys).filter { it.statePath == null && it.game.pkg == pkg }.map { it.game.path }.toSet()

object Conflicts {
    /**
     * Which emulator on this device made RomM's save of [romId] from [updatedAt], when it isn't the one of
     * [pkg]. RomM tells only when it got a save, which can be long after it was played. A save that came
     * down from RomM has the time of the download, so it tells nothing.
     */
    fun playedHere(
        records: SyncRecords,
        romId: Int,
        updatedAt: String?,
        pkg: String,
    ): PlayedHere? =
        records.games
            .filter { (key, record) ->
                key.pkg != pkg &&
                    record.romId == romId &&
                    updatedAt != null &&
                    record.syncedSaveAt == updatedAt &&
                    // Uploaded last, or its files would have the time of a download.
                    record.pulledAtMs.let { it == null || it < (record.uploadedAtMs ?: 0) }
            }.firstNotNullOfOrNull { (key, record) -> record.snapshot.changedAtMs()?.let { PlayedHere(key.pkg, it) } }

    /**
     * Stores the player's [choice] about [shown] for the next sync and takes it off the list. Null
     * when that question no longer waits, or is now about other saves than the player saw.
     */
    fun answer(
        records: SyncRecords,
        shown: Conflict,
        choice: Choice,
    ): SyncRecords? {
        val key = shown.key
        if (records.conflicts[key] != shown) return null
        val answer = Answer(choice, shown.local, shown.remoteId, shown.remoteUpdatedAt, shown.isUnread)
        return records.copy(conflicts = records.conflicts - key, answers = records.answers + (key to answer))
    }
}

/**
 * The answers by key. One this version can't use is left out so the rest of the records still load,
 * and its game is asked about again. That is a choice a newer version added, or a bare choice as
 * alpha.2 stored it. A bare choice doesn't say what save it was about.
 */
object AnswersSerializer : KnownEntries<ConflictKey, Answer>(
    MapSerializer(ConflictKey.AsText, Answer.serializer()),
    { (it as? JsonObject)?.get("choice").isNameIn(Choice.serializer()) },
)
