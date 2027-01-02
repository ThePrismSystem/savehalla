package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CardTitles
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SwitchFolders
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncedAs
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.lostState
import io.github.theprismsystem.savehalla.core.backup.settled
import io.github.theprismsystem.savehalla.core.backup.syncedWith
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.backup.withSigilState
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import java.io.File

/**
 * The content path to restore [target]'s save under. For an emulator that names a card after the
 * game's title, this has the title its card has. A game without a card gets the title it should
 * have. Null when that can't be told.
 */
internal fun EmulatorRun.restorePath(
    target: GameTarget,
    identity: GameIdentity,
): String? {
    val byTitle = definition.cardsNamedByTitle && optionsFor(identity)[CARD_TYPE] == PER_TITLE
    val unnamed = byTitle && target.contentPath in target.paths
    return if (unnamed) CardTitles.guessFor(target) else target.contentPath
}

private const val CARD_TYPE = "Card1Type"
private const val PER_TITLE = "PerGameTitle"

/**
 * Whether [unit] has the size RomM listed for [save]. A save's hash is of what's in it, which only
 * sigil can tell. So the size is what shows a proxy's page or a cut-off file sent in its place.
 */
internal fun isWhole(
    unit: File,
    save: RommSave,
): Boolean = save.sizeBytes == null || save.sizeBytes == unit.length()

/** Whether the save in [unit] has files of other Switch games than [game], as earlier versions could upload. */
internal fun EmulatorRun.holdsOthers(
    unit: File,
    game: GameIdentity,
): Boolean =
    definition.layout == SwitchFolders.LAYOUT &&
        ZipNames.of(unit).orEmpty().any { SwitchFolders.isOfAnother(it, game.titleId) }

/**
 * Whether [file] is the state RomM listed. RomM hashes a state as the MD5 of its bytes, or its own
 * way when the state is a zip archive. A zip, or a state listed without a hash, isn't checked.
 */
internal fun matchesRomm(
    file: File,
    hash: String?,
): Boolean =
    hash == null ||
        ZipNames.of(file) != null ||
        FileHasher.hash(file).md5.equals(hash, ignoreCase = true)

/** A downloaded save and the name RomM has for it, by which sigil tells which of a console's memories it's for. */
internal class NamedUnit(
    val file: File,
    val name: String,
)

/**
 * [pulled] is RomM's save the next sync compares with, recorded once it's restored. An older
 * version has none, and the record says to upload it instead.
 */
internal class SaveRestore(
    val target: GameTarget,
    val identity: GameIdentity,
    val unit: NamedUnit,
    val here: SaveFiles,
    val overwriteLocal: Boolean,
    val pulled: SyncedAs?,
)

/** Whether any of the save files [seen], by path below the save root, is gone or changed. */
internal suspend fun PullPass.changedSince(seen: Map<String, FileEntry>): Boolean =
    seen.entries.groupBy({ it.key.substringBeforeLast('/', "") }).any { (folder, files) ->
        val path = if (folder.isEmpty()) run.saveRoot else "${run.saveRoot}/$folder"
        val now = access.entriesIn(path).associateBy { it.path }
        files.any { (file, entry) -> SaveSnapshot.differs(now[file.substringAfterLast('/')], entry) }
    }

/** Whether the game's files changed since [save] was decided, or there is a new one that sigil won't ask about. */
internal suspend fun PullPass.changedBefore(
    save: SaveRestore,
    records: SyncRecords,
): Boolean {
    val look = save.here.look?.takeIf { records.isReplacedUnasked(run, save) }
    val hasNew = look?.invoke().orEmpty().any { it !in save.here.seen }
    // The look takes a while, so the files are compared after it.
    return hasNew || changedSince(save.here.seen)
}

/** Whether [save] replaces the one on the device without a look at what changed there. */
internal fun SyncRecords.isReplacedUnasked(
    run: EmulatorRun,
    save: SaveRestore,
): Boolean {
    val record = game(run.pkg, save.target.game.path).forRom(save.target.romId)
    // The record already told that the save on the device is the one last synced.
    return save.overwriteLocal ||
        record?.sigilBehind == true ||
        lostState(run.pkg, save.identity, run.definition.layout, record)
}

/** [all] once [save] is in place, at [nowMs]. */
internal fun restored(
    all: SyncRecords,
    run: EmulatorRun,
    save: SaveRestore,
    result: RestoreResult.Restored,
    nowMs: Long,
): SyncRecords {
    val path = save.target.game.path
    val pulled = save.pulled
    val recorded =
        all.withGame(path, save.target.romId, run.pkg) {
            val restored =
                it.copy(
                    errors = it.errors.saveSynced(),
                    putBackHere = pulled == null,
                    saveMissing = false,
                    sigilBehind = false,
                    copyOf = null,
                )
            if (pulled == null) {
                restored
            } else {
                restored
                    .syncedWith(pulled.base, pulled.slot, pulled.updatedAt, pulled.layout)
                    .copy(
                        layout = run.definition.layout,
                        saveFolders = run.foldersOf(save.target, save.here.paths.toSet()),
                        pulledAtMs = nowMs,
                    )
            }
        }
    val known =
        recorded
            .withSigilState(run.pkg, save.identity, run.definition.layout, result.state)
            .let { it.copy(withoutSave = it.withoutSave - GameKey(run.pkg, path)) }
    return if (pulled == null) known else known.settled(ConflictKey(GameKey(run.pkg, path)))
}

/**
 * This record once the files of [copy] are back in place. The next sync then uploads the save as the newest. A
 * copy that [isState] says nothing of the save. Its state differs from the one last synced, so it goes up by itself.
 */
internal fun GameRecord.restoredFrom(
    copy: SafetyCopy,
    isState: Boolean,
): GameRecord {
    val states = copy.paths.fold(errors) { errors, path -> errors.stateSynced(path) }
    return if (isState) {
        copy(errors = states)
    } else {
        copy(errors = states.saveSynced(), putBackHere = true, saveMissing = false, copyOf = null)
    }
}
