package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.retroarch.CoreChoice
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.KnownEntries
import io.github.theprismsystem.savehalla.core.store.isNameIn
import io.github.theprismsystem.savehalla.core.sync.Answer
import io.github.theprismsystem.savehalla.core.sync.AnswersSerializer
import io.github.theprismsystem.savehalla.core.sync.Conflict
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer

/**
 * What was last backed up, per emulator package and local game path, and sigil's state in base64.
 */
@Serializable
data class SyncRecords(
    val games: Map<GameKey, GameRecord> = emptyMap(),
    val sigilState: Map<SigilStateKey, String> = emptyMap(),
    /** The save root each emulator package's last run found. */
    val saveRoots: Map<String, String> = emptyMap(),
    /** The folders with each package's saves: its save root, one for each core or console, and any a setting moved. */
    val groupFolders: Map<String, Set<String>> = emptyMap(),
    /** The profiles an emulator package keeps saves for, when sigil asked which one to read. */
    val profileChoices: Map<String, List<String>> = emptyMap(),
    /** Saves and states that changed on both sides, by [Conflict.key]. */
    val conflicts: Map<ConflictKey, Conflict> = emptyMap(),
    /** The player's answers to conflicts, by [Conflict.key], for the next sync to act on. */
    @Serializable(with = AnswersSerializer::class)
    val answers: Map<ConflictKey, Answer> = emptyMap(),
    /**
     * The safety copies of restores that haven't finished. Each is noted before a restore writes
     * anything, so the next run puts back one that is cut off. The game isn't planned until then.
     * They are about this device's files, so they outlive a change of server.
     */
    val pendingPutBacks: Map<GameKey, String> = emptyMap(),
    /** What sigil said of those restores, for the saves they left when their safety copy is lost. */
    val unfinished: Map<GameKey, UnfinishedRestore> = emptyMap(),
    /** Packages whose own sync sends saves and states to this RomM server, so SaveHalla leaves them alone. */
    val ownSync: Set<String> = emptySet(),
    /** Games a per-core emulator has no core for yet. */
    val noCore: Set<GameKey> = emptySet(),
    /** The cores that could play a game with a save here or in RomM, when nothing tells which one does. */
    val coreQuestions: Map<GameKey, List<CoreChoice>> = emptyMap(),
    /** Games whose saves can't be backed up, and why. */
    @Serializable(with = LeftOutSerializer::class)
    val leftOut: Map<GameKey, LeftOut> = emptyMap(),
    /** The save root a run found in place of the one in [saveRoots] when no setting named it. The next run uses it. */
    val movedRoots: Map<String, String> = emptyMap(),
    /** Why each emulator package's last run stopped early. A run that finishes clears it. */
    val emulatorErrors: Map<String, EmulatorError> = emptyMap(),
    /** The games in RomM each emulator package has a save of, but no file SaveHalla knows. By RomM's title. */
    val withoutFile: Map<String, List<String>> = emptyMap(),
    /**
     * What the other saves of each emulator package are called, those of no game file that SaveHalla knows: the name
     * of the game's file, or the ID of the game. RomM can lack those games too.
     */
    val savesWithoutGame: Map<String, List<String>> = emptyMap(),
    /** As [savesWithoutGame], those of systems that SaveHalla doesn't sync for the emulator. */
    val savesOfOtherSystems: Map<String, List<String>> = emptyMap(),
    /** Emulator packages whose save folder has never been there, as before their first start. */
    val notSetUp: Set<String> = emptySet(),
    /** The hash of each save whose upload failed last time. RomM can have stored it all the same. */
    val triedUploads: Map<GameKey, String> = emptyMap(),
    /** The saves on cards that games share that no game is known for. The player is asked. */
    val unclaimed: List<CardSave> = emptyList(),
    /** The player's answers to those. They are about this device's files, so they outlive a change of server. */
    val cardClaims: List<CardClaim> = emptyList(),
    /** Games that only have a card with no save of theirs, so there is nothing to back up, by the card's layout. */
    val withoutSave: Map<GameKey, String> = emptyMap(),
    /** The games in RetroArch's history by package, the last played first. */
    val lastPlayed: Map<String, List<String>> = emptyMap(),
    /**
     * What became of the safety copies that wait no longer, until a finished run tells of it. It is about this
     * device's files, so it outlives a change of server.
     */
    val putBackNews: Map<GameKey, PutBackNews> = emptyMap(),
    /** Why the last try to put back a safety copy in [pendingPutBacks] failed. */
    val putBackTrouble: Map<GameKey, String> = emptyMap(),
    /** Games whose automatic state went to the safety copy with the save, until a finished run tells of it. */
    val movedStates: Set<GameKey> = emptySet(),
)

/** Why SaveHalla can't back up a game that is in RomM. */
@Serializable
enum class LeftOut {
    /** Its ID can't be read from the file, so none of the saves can be told to be its. */
    @SerialName("NO_ID")
    NO_ID,

    /** RetroArch's history can't be read, and no playlist names the game's core. */
    @SerialName("HISTORY_UNREADABLE")
    HISTORY_UNREADABLE,

    /** The core's info file, which names its save folder, is missing or unreadable. */
    @SerialName("NO_CORE_INFO")
    NO_CORE_INFO,

    /** Its save folder also holds other saves, so none can be told to be only its own. */
    @SerialName("SHARED_FOLDER")
    SHARED_FOLDER,

    /** Its save isn't in the folder of an installed core, so RetroArch doesn't read it. */
    @SerialName("NO_CORE_FOLDER")
    NO_CORE_FOLDER,

    /** The emulator has a newer save of its own that it hasn't put in the player's save folder yet. */
    @SerialName("NEWER_IN_APP")
    NEWER_IN_APP,

    /** The player's save folder keeps saves in a format that SaveHalla can't read. */
    @SerialName("OTHER_FORMAT")
    OTHER_FORMAT,

    /** One of the folders where the emulator looks for the save is on an SD card that isn't in. */
    @SerialName("NO_CARD")
    NO_CARD,

    /** It is in an archive, and the emulator names the save after the file in it. */
    @SerialName("ARCHIVE")
    ARCHIVE,

    /** Another game's file has the same name, and the emulator keeps one save for both. */
    @SerialName("SHARED_NAME")
    SHARED_NAME,
    ;

    /** Whether it has a save that other games use too. Its record then tells of no save that is its own. */
    val isShared: Boolean get() = this == SHARED_FOLDER || this == SHARED_NAME
}

/** The games left out, without those whose reason a newer version added. The next sync finds the reason again. */
object LeftOutSerializer : KnownEntries<GameKey, LeftOut>(
    MapSerializer(GameKey.AsText, LeftOut.serializer()),
    { it.isNameIn(LeftOut.serializer()) },
)

/** Every folder that the last run of [pkg] looked for saves in. */
fun SyncRecords.foldersOf(pkg: String): Set<String> = setOfNotNull(saveRoots[pkg]) + groupFolders[pkg].orEmpty()

/** The questions which core plays a game that keep its save from syncing. */
val SyncRecords.openCoreQuestions: Map<GameKey, List<CoreChoice>>
    get() = coreQuestions.filterKeys { it in noCore && it !in leftOut }

/** Without the questions about emulators that aren't [watched]. Nothing would act on the answers. */
fun SyncRecords.askingFor(watched: Set<String>): SyncRecords =
    copy(
        coreQuestions = coreQuestions.filterKeys { it.pkg in watched },
        unclaimed = unclaimed.filter { it.pkg in watched },
        conflicts = conflicts.filterKeys { it.game.pkg in watched },
    )

/** Sigil's [state], in base64, that marks a restore as stopped partway, and whose saves it's about. */
@Serializable
data class UnfinishedRestore(
    val key: SigilStateKey,
    val state: String,
)

/** What to tell of a safety copy that waits no longer. [cards] went back with it and have other games' saves too. */
@Serializable
data class PutBackNews(
    val end: PutBackEnd,
    val cards: Set<String> = emptySet(),
)

/** How a safety copy's wait ended, where the player should know. PutBacks.Done says what each one means. */
enum class PutBackEnd { LOST, REPLACED, MIXED, ON_DRIVE, PLAYED_ON, CARD_GONE, EMULATOR_GONE }

/** What stopped an emulator's last sync run, or what a run that finished says the player should look at, and when. */
@Serializable
data class EmulatorError(
    val message: String,
    val atMs: Long,
    /** Whether the run finished. */
    val ran: Boolean = false,
)

/** Notes [error] for [pkg]. True when its message differs from the one noted before, so the player hears of it. */
fun SyncRecords.withEmulatorError(
    pkg: String,
    error: EmulatorError,
): Pair<SyncRecords, Boolean> =
    copy(emulatorErrors = emulatorErrors + (pkg to error)) to (emulatorErrors[pkg]?.message != error.message)

/** [snapshot] holds the save and state files as they were when last backed up or found unchanged. */
@Serializable
data class GameRecord(
    val romId: Int,
    val snapshot: Map<String, FileEntry> = emptyMap(),
    val contentHash: String? = null,
    val uploadedAtMs: Long? = null,
    /** The states as last synced, by their file's path below the save root. */
    val states: Map<String, StateRecord> = emptyMap(),
    /** Where earlier versions kept one error for save and states alike. Only read, by [upgraded]. */
    val lastError: String? = null,
    val errors: GameErrors = GameErrors(),
    /** The emulator package that last backed the game up. */
    val pkg: String? = null,
    /** The version of the emulator that made the save last uploaded. */
    val emulatorVersion: String? = null,
    /** The RomM slot [contentHash] was last synced with. */
    val slot: String? = null,
    /** The sigil layout the save was last synced in: for RetroArch, that of the core that plays the game. */
    val layout: String? = null,
    /** Where alpha.2 kept [states], by slot. Only read, by [withStatesByFile]. */
    val stateHashes: Map<Int, String> = emptyMap(),
    /** RomM's own hash of each of [stateHashes]. */
    val stateRemoteHashes: Map<Int, String> = emptyMap(),
    /** When a save or state last came down from RomM. */
    val pulledAtMs: Long? = null,
    /** Where alpha.2 kept [SyncRecords.pendingPutBacks]. Only read, by [upgraded]. */
    val pendingPutBack: String? = null,
    /** RomM's ID for the save last pulled, kept when RomM had no hash for it and [contentHash] is null. */
    val pulledSaveId: Int? = null,
    /** RomM's own time for the save last synced. An older one in RomM later on is no newer save to pull. */
    val syncedSaveAt: String? = null,
    /** The layout RomM has the save last synced in. It can be another emulator's. Null in older records. */
    val syncedLayout: String? = null,
    /** RomM's row of the save last synced. Null in older records. */
    val syncedRow: SyncedRow? = null,
    /**
     * The player put an older save back. Sigil then finds the save its last restore replaced and wants
     * that restore again, but this one is to go up.
     */
    val putBackHere: Boolean = false,
    /** Sigil's state still names the save before this one, so it would take this one for a change of the player's. */
    val sigilBehind: Boolean = false,
    /** The folders that held the save when it was last synced, as [EmulatorRun.foldersOf] gives them. */
    val saveFolders: Set<String> = emptySet(),
    /** Where the save is, for the player: its file, or the folder of several, that with the most files first. */
    val savePlaces: List<String> = emptyList(),
    /** The save was gone from the device after the last sync, so one that is there now is a new one. */
    val saveMissing: Boolean = false,
    /** The profile the save last synced is from, empty for none. Null in the records of alpha.3 and before. */
    val profile: String? = null,
    /** The save is a copy that another emulator is to send to RomM. */
    val copyOf: CopyOf? = null,
) {
    /** What to tell the player of [errors]. */
    val problem: String? get() = errors.all.firstOrNull()

    /** Whether a save or state of the game was ever the same here and in RomM. */
    val hasSynced: Boolean
        get() = hasSyncedSave || inRommAtMs != null || states.isNotEmpty()

    /**
     * As [hasSynced], without the save states. [pulledAtMs] can be that of a state, so it counts only without
     * [states]: a record from a restored data folder has nothing but the times.
     */
    val hasSyncedSave: Boolean
        get() =
            contentHash != null ||
                pulledSaveId != null ||
                uploadedAtMs != null ||
                (pulledAtMs != null && states.isEmpty())

    /** When a save or state last went to RomM. */
    val sentAtMs: Long? get() = (states.values.map { it.rommAtMs } + uploadedAtMs).filterNotNull().maxOrNull()

    /** When a save or state last went to RomM or came from it, so when RomM's copy is known to be from. */
    val inRommAtMs: Long? get() = listOfNotNull(uploadedAtMs, pulledAtMs).maxOrNull()
}

/** The save the device and RomM last had in common: by its hash, or by RomM's ID when RomM had no hash for it. */
sealed interface SyncedBase {
    data class Hash(
        val hash: String,
    ) : SyncedBase

    data class RommId(
        val id: Int,
    ) : SyncedBase

    companion object {
        fun of(save: RommSave): SyncedBase = save.contentHash?.let(::Hash) ?: RommId(save.id)

        /** As stored: a [hash], or the [id] of a save without one. */
        internal fun of(
            hash: String?,
            id: Int?,
        ): SyncedBase? = hash?.let(::Hash) ?: id?.let(::RommId)
    }
}

/**
 * A save in RomM by its [id], with the [hash] and file [extension] it had. After RomM went back to a backup, another
 * save can get the ID. A copy that was never sent itself has the row of a later save, which the emulator that it came
 * from sent.
 */
@Serializable
data class SyncedRow(
    val id: Int,
    val hash: String? = null,
    val extension: String? = null,
) {
    fun isOf(save: RommSave): Boolean = id == save.id && hash.equals(save.contentHash, ignoreCase = true)

    companion object {
        fun of(save: RommSave) = SyncedRow(save.id, save.contentHash, save.extension)
    }
}

/** The save last synced, with whichever slot. Null when none was. */
val GameRecord.base: SyncedBase?
    get() = SyncedBase.of(contentHash, pulledSaveId)

/**
 * This record once the save on the device and [base] in RomM's [slot], last changed there at [updatedAt] and [madeIn]
 * a layout, with this [row], are the same. All of these fields change here, so they tell of one save. Only
 * [GameRecord.slot] and [GameRecord.syncedSaveAt] can be completed or cleared elsewhere, for the save they are already
 * about.
 */
fun GameRecord.syncedWith(
    base: SyncedBase,
    slot: String,
    updatedAt: String?,
    madeIn: String?,
    row: SyncedRow?,
): GameRecord =
    copy(
        contentHash = (base as? SyncedBase.Hash)?.hash,
        pulledSaveId = (base as? SyncedBase.RommId)?.id,
        slot = slot,
        syncedSaveAt = updatedAt,
        syncedLayout = madeIn,
        syncedRow = row,
        saveMissing = false,
        errors = errors.saveSynced(),
        copyOf = null,
    )

/** A save as RomM has it: its [base] to compare with, [slot], [layout] and [row], and when it last changed. */
class SyncedAs(
    val base: SyncedBase,
    val slot: String,
    val updatedAt: String?,
    val layout: String?,
    val row: SyncedRow?,
) {
    companion object {
        fun of(save: RommSave) =
            SyncedAs(SyncedBase.of(save), Settings.SHARED_SLOT, save.updatedAt, save.emulator, SyncedRow.of(save))

        /** The save [record] was last synced with, if any. */
        fun of(record: GameRecord?): SyncedAs? {
            val base = record?.base
            val slot = record?.slot
            return if (base == null || slot == null) {
                null
            } else {
                SyncedAs(base, slot, record.syncedSaveAt, record.syncedLayout ?: record.layout, record.syncedRow)
            }
        }
    }
}

/** Why each part of a game last failed to sync, until that part syncs: [states] by the file's path below the root. */
@Serializable
data class GameErrors(
    val save: String? = null,
    val pull: String? = null,
    val states: Map<String, String> = emptyMap(),
) {
    val all: List<String> get() = listOfNotNull(save, pull) + states.values

    /** These once the save on the device and RomM's are the same, however that came about. */
    fun saveSynced() = copy(save = null, pull = null)

    fun stateSynced(path: String) = copy(states = states - path)

    fun stateFailed(
        path: String,
        message: String,
    ) = copy(states = states + (path to message))
}

/**
 * A state file with the hash [sha256] when last synced, and RomM's [version] of it. [slot] is for showing.
 * [folder] is the real one it was in, or null where an older version noted it.
 */
@Serializable
data class StateRecord(
    val slot: Int,
    val sha256: String,
    val version: String? = null,
    val folder: String? = null,
    /** When RomM got it, by its own clock. Null where an older version noted the state. */
    val rommAtMs: Long? = null,
)

/** [pkg]'s record of the game at [path]. */
fun SyncRecords.game(
    pkg: String,
    path: String,
): GameRecord? = games[GameKey(pkg, path)]

/** This record, unless it's for another RomM game: a game matched to another one starts over. */
fun GameRecord?.forRom(romId: Int): GameRecord? = this?.takeIf { it.romId == romId }

/**
 * The [watched] packages that have a save of each game, by its path: those that synced it, and those that can't
 * back it up. One that is left out only for its core or its ID counts when no other package syncs the game.
 */
fun SyncRecords.packagesByGame(watched: Set<String>): Map<String, List<String>> {
    val left = leftOut.filter { (key, why) -> why.isShared || onlyThere(key) }.keys
    return (games.keys + left + noCore.filter(::onlyThere))
        .filter { it.pkg in watched }
        .distinct()
        .groupBy({ it.path }, { it.pkg })
}

private fun SyncRecords.onlyThere(key: GameKey) = games.keys.none { it.path == key.path && it.pkg != key.pkg }

/** [pkg]'s records by game path. */
fun SyncRecords.forPackage(pkg: String): Map<String, GameRecord> =
    games.filterKeys { it.pkg == pkg }.mapKeys { it.key.path }

/** Changes [pkg]'s record of the game. A game now matched to another ROM starts a fresh one. */
internal fun SyncRecords.withGame(
    path: String,
    romId: Int,
    pkg: String,
    change: (GameRecord) -> GameRecord,
): SyncRecords {
    val key = GameKey(pkg, path)
    val current = games[key].forRom(romId) ?: GameRecord(romId)
    return copy(games = games + (key to change(current).copy(pkg = pkg)))
}
