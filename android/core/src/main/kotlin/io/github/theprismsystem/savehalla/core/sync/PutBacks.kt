package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.PutBackEnd
import io.github.theprismsystem.savehalla.core.backup.PutBackNews
import io.github.theprismsystem.savehalla.core.backup.SwitchFolders
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.drive.DriveSaves
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.store.forceNames
import java.io.File
import java.io.IOException

/**
 * Writes safety copies back after a restore that stopped partway. This happens at once, or on the
 * emulator's next run, unless the player has saved over what the restore left by then.
 */
class PutBacks(
    private val safety: SafetyCopies,
    private val records: JsonFileStore<SyncRecords>,
    private val drives: DriveSaves? = null,
) {
    private val otherMakers = OtherMakersFiles(safety, records)

    /** How long the copies have been kept. */
    internal val ages get() = safety.ages

    /**
     * Writes [kept] back where it came from and removes what the restore added. Null once that is done, else why it
     * failed. The files of [except] stay as they are.
     */
    internal suspend fun write(
        kept: KeptCopy,
        access: SaveRootAccess,
        except: Set<String> = emptySet(),
    ): String? =
        try {
            kept.putBack(except) { path, from -> access.write(path, from) }
            kept.added().filter { it !in except && access.exists(it) }.forEach { access.remove(it) }
            null
        } catch (e: IOException) {
            e.reason
        }

    /**
     * Notes in [kept] what the stopped restore left in each file, so the later put-back can tell
     * whether the player has saved since. Without the note, the put-back goes ahead.
     */
    internal suspend fun noteLeft(
        kept: KeptCopy,
        access: SaveRootAccess,
    ) {
        try {
            if (isOnMissingCard(kept, kept.whole(), access)) return
            val touched = kept.origins() + kept.added()
            LeftNote(kept.folder).write(
                touched.associateWith { if (access.exists(it)) access.sha256(it) else null },
            )
        } catch (_: IOException) {
            // Can't read them either: nothing to compare with later.
        }
    }

    /**
     * What became of the waiting safety copies, by game path. Those of [lost] are gone or damaged and
     * waited for no longer. Those of [replaced] went back over files the player may have saved since,
     * which are now a safety copy themselves. Those of [mixed] hold saves of other games too, so they
     * didn't go back. Those of [onDrive] are empty, as the game had no save before, and what the restore wrote to
     * the Xbox drive can't be removed. Those of [waiting] couldn't go back yet, each with the reason.
     * The player saved over some files of those of [playedOn], and the others are of another save. [cards]
     * are the files that went back in [replaced] and hold saves of other games too. Those of [cardGone] are of files
     * on an SD card that is out, and the emulator now saves somewhere else. Those of [emulatorGone] are of an emulator
     * that isn't on the device any more, and nothing tells where its files were.
     */
    data class Done(
        val lost: List<String> = emptyList(),
        val replaced: List<String> = emptyList(),
        val mixed: List<String> = emptyList(),
        val onDrive: List<String> = emptyList(),
        val waiting: Map<String, String> = emptyMap(),
        val playedOn: List<String> = emptyList(),
        val cards: Set<String> = emptySet(),
        val cardGone: List<String> = emptyList(),
        val emulatorGone: List<String> = emptyList(),
    )

    /** Writes back [pkg]'s safety copies that didn't go back when their restore stopped. */
    suspend fun pending(
        pkg: String,
        access: SaveRootAccess,
    ): Done = pending(pkg) { access }

    /** As above, for those of its copies for which [reach] gives a way to their files. */
    internal suspend fun pending(
        pkg: String,
        reach: (KeptCopy) -> SaveRootAccess?,
    ): Done {
        val outcomes =
            records
                .read()
                .pendingPutBacks
                .filterKeys { it.pkg == pkg }
                .mapNotNull { (key, path) ->
                    val kept = KeptCopy(File(path))
                    val outcome =
                        if (kept.isUntouched) {
                            records.update { it.withoutPutBack(key) }
                            Outcome.Settled
                        } else {
                            reach(kept)?.let { settle(key, kept, it) }
                        }
                    outcome?.let { key.path to it }
                }

        fun those(outcome: Outcome) = outcomes.filter { it.second == outcome }.map { it.first }
        return Done(
            those(Outcome.Lost),
            those(Outcome.Replaced),
            those(Outcome.Mixed),
            those(Outcome.OnDrive),
            outcomes.mapNotNull { (game, end) -> (end as? Outcome.Waiting)?.why?.let { game to it } }.toMap(),
            those(Outcome.PlayedOn),
            those(Outcome.Replaced)
                .flatMap {
                    records
                        .read()
                        .putBackNews[GameKey(pkg, it)]
                        ?.cards
                        .orEmpty()
                }.toSet(),
        )
    }

    /** Puts [kept] back if it can and has to, and notes in the records how that went. */
    private suspend fun settle(
        key: GameKey,
        kept: KeptCopy,
        access: SaveRootAccess,
    ): Outcome {
        val manifest = kept.whole(read = true)
        val cards = records.read().cardsWith(key)
        // Without the card, its files look removed. They wait until it is in.
        if (isOnMissingCard(kept, manifest, access)) return Outcome.Waiting(null)
        val outcome =
            try {
                val files = reach(kept, manifest, access)
                if (manifest != null) otherMakers.putBack(key, kept, LeftNote(kept.folder).read(), access)
                when {
                    manifest == null -> Outcome.Lost
                    // An earlier version took a folder of many games for one save. The others may be played since.
                    holdsOthers(kept, manifest) -> Outcome.Mixed
                    files == null ->
                        if (isSoundOnDrive(key, kept, manifest.root, access)) Outcome.Settled else Outcome.OnDrive
                    // The player's own save since then is newer than the copy, which stays in the safety folder.
                    else -> savedSince(kept, files) ?: wentBack(kept, manifest, files)
                }
            } catch (e: IOException) {
                // A file that can't be read now. The other games still sync.
                Outcome.Waiting(e.reason)
            }
        // The player hears only now to look for it in the older saves, so its age counts from now.
        if (outcome == Outcome.PlayedOn || outcome == Outcome.Mixed) safety.ages.forget(kept.folder.name)
        records.update { all ->
            val news = outcome.end?.let { PutBackNews(it, cards.takeIf { outcome == Outcome.Replaced }.orEmpty()) }
            val settled = all.withoutMistakes(outcome, key, kept).after(outcome, key)
            if (news == null) settled else settled.copy(putBackNews = settled.putBackNews + (key to news))
        }
        return outcome
    }

    /**
     * What to write [kept] back with. For one of a drive, that is the one game's saves there. Null when there is
     * nothing to write back, as the game had no save and sigil can't take one off a drive.
     */
    private fun reach(
        kept: KeptCopy,
        manifest: KeptCopy.Manifest?,
        access: SaveRootAccess,
    ): SaveRootAccess? =
        if (manifest != null && XboxDriveImage.FILE in manifest.paths) {
            XboxDriveImage.gameIn(File(kept.folder, XboxDriveImage.FILE))?.let { game ->
                checkNotNull(drives).over(access, manifest.root, game)
            }
        } else {
            access
        }

    /**
     * Whether nothing half written is on the drive after the stopped restore that [kept] is of, for a game that had no
     * save there before: nothing was written, or the player has saved since. Sigil's note of the restore has its ID.
     */
    private suspend fun isSoundOnDrive(
        key: GameKey,
        kept: KeptCopy,
        root: String,
        access: SaveRootAccess,
    ): Boolean {
        val left = LeftNote(kept.folder).read()
        val id =
            records
                .read()
                .unfinished[key]
                ?.key
                ?.saveId
        return when {
            !kept.wrote || left?.values?.all { it.isNullOrEmpty() } == true -> true
            left == null || id == null -> false
            else ->
                try {
                    savedSince(kept, checkNotNull(drives).over(access, root, XboxDriveImage.gameOf(id))) != null
                } catch (_: IOException) {
                    false
                }
        }
    }

    /**
     * Keeps a copy of the files as they are when nothing says what the restore left in them, as
     * after the app was killed. The player may have saved over them since, also over those the
     * restore added. Null once that is done, else why it can't be yet.
     */
    private suspend fun asLeft(
        kept: KeptCopy,
        access: SaveRootAccess,
    ): String? {
        if (LeftNote(kept.folder).read() != null) return null
        return try {
            if (safety.again(kept, access::exists, access::copy) != null) File(kept.folder, UNSURE).writeText("")
            noteLeft(kept, access)
            null
        } catch (e: IOException) {
            e.reason
        }
    }

    /**
     * Puts [kept] back, with a note of what the restore left. A drive is changed in place, and the hash of a save on it
     * is not that of the copy. So the note no longer fits once a write began, and a new one is made when it fails.
     */
    private suspend fun wentBack(
        kept: KeptCopy,
        manifest: KeptCopy.Manifest,
        access: SaveRootAccess,
    ): Outcome {
        asLeft(kept, access)?.let { return Outcome.Waiting(it) }
        val onDrive = XboxDriveImage.FILE in manifest.paths
        if (onDrive) {
            LeftNote(kept.folder).delete()
            // After a power cut, the old note would take the half written save for the player's.
            kept.folder.forceNames()
        }
        val why = write(kept, access, kept.others)
        if (onDrive && why != null) noteLeft(kept, access)
        return when {
            why != null -> Outcome.Waiting(why)
            File(kept.folder, UNSURE).isFile -> Outcome.Replaced
            else -> Outcome.Settled
        }
    }

    /**
     * What to do with files that are no longer as the restore left them. Null when they still are, or only an earlier
     * put-back that stopped partway changed them. What that one did is known: a file is as in the copy again, or one
     * that the restore added is gone.
     */
    private suspend fun savedSince(
        kept: KeptCopy,
        access: SaveRootAccess,
    ): Outcome? {
        val manifest = kept.manifest()
        val before =
            manifest.origins.entries.associate { (name, origin) ->
                origin to (manifest.seals[name]?.sha256 ?: FileHasher.sha256(File(kept.folder, name)))
            }
        // What became of another game's file says nothing of this save.
        val left = LeftNote(kept.folder).read().orEmpty() - kept.others
        val now = left.keys.associateWith { if (access.exists(it)) access.sha256(it) else null }
        val played = now.filter { (path, hash) -> hash != left[path] && hash != before[path] }.keys
        // The player went on from files that the restore had changed. So any other one is of another save than theirs,
        // also one that the put-back had already put back.
        val wasHalf = left.any { (path, hash) -> hash != before[path] }
        val others = now.filter { (path, hash) -> hash != null && path !in played }
        return when {
            played.isEmpty() -> null
            !wasHalf || others.isEmpty() -> Outcome.Settled
            else -> Outcome.PlayedOn
        }
    }

    private companion object {
        /** Marks a copy whose restore's files were kept too, as they could be the player's. */
        const val UNSURE = "unsure"
    }
}

/** Whether a file that [kept] is of is on an SD card that isn't in. */
internal suspend fun isOnMissingCard(
    kept: KeptCopy,
    manifest: KeptCopy.Manifest?,
    access: SaveRootAccess,
): Boolean =
    manifest != null &&
        access.offMissingCard((manifest.origins.values + kept.added()).map(access::realPath)) != null

private const val COPY_MIXED =
    "A restore stopped partway, and the backup from before it also holds saves of other games"
private const val COPY_LOST = "A restore stopped partway, and the backup of the save from before it is gone"
private const val LEFT_ON_DRIVE =
    "A restore stopped partway, and SaveHalla can't remove what it wrote to the Xbox drive. " +
        "Restore the save again."

/** What became of one waiting copy. */
private sealed interface Outcome {
    data object Lost : Outcome

    data object Replaced : Outcome

    data object Mixed : Outcome

    data object OnDrive : Outcome

    data object PlayedOn : Outcome

    /** It went back, or nothing of it has to. */
    data object Settled : Outcome

    /** It can't go back yet. [why] is null while the SD card with the files is out, which the run itself tells. */
    class Waiting(
        val why: String?,
    ) : Outcome
}

/** What the player should hear of this outcome. One that waits is told at each run, so it has no end yet. */
private val Outcome.end: PutBackEnd?
    get() =
        when (this) {
            Outcome.Lost -> PutBackEnd.LOST
            Outcome.Replaced -> PutBackEnd.REPLACED
            Outcome.Mixed -> PutBackEnd.MIXED
            Outcome.OnDrive -> PutBackEnd.ON_DRIVE
            Outcome.PlayedOn -> PutBackEnd.PLAYED_ON
            Outcome.Settled, is Outcome.Waiting -> null
        }

/** These records once the copy for the game under [key] has come to [outcome]. */
private fun SyncRecords.after(
    outcome: Outcome,
    key: GameKey,
): SyncRecords =
    when (outcome) {
        Outcome.Lost -> withoutPutBack(key, COPY_LOST)
        Outcome.Mixed -> withoutPutBack(key, COPY_MIXED)
        Outcome.OnDrive -> withoutPutBack(key, LEFT_ON_DRIVE)
        Outcome.Replaced, Outcome.Settled, Outcome.PlayedOn -> withoutPutBack(key)
        is Outcome.Waiting -> withPutBackWaiting(key).withPutBackTrouble(key, outcome.why)
    }

/**
 * These records without the saves last synced that can be others than those that are there now. Other games and
 * emulators didn't wait for a copy without places, of an earlier version. What a lost copy leaves there can be damaged.
 * When nothing went back, the files are still what they synced.
 */
private fun SyncRecords.withoutMistakes(
    outcome: Outcome,
    key: GameKey,
    kept: KeptCopy,
): SyncRecords {
    val wentBack = outcome == Outcome.Replaced || outcome == Outcome.Settled
    return when {
        outcome == Outcome.Lost -> comparingAnew(key, kept, andOwn = true)
        wentBack && CopyPlaces(kept.folder).read().isEmpty() -> comparingAnew(key, kept, andOwn = false)
        else -> this
    }
}

/** Whether [kept] has saves of several Switch games, or its restore added them. */
private fun holdsOthers(
    kept: KeptCopy,
    manifest: KeptCopy.Manifest,
): Boolean = SwitchFolders.holdOthers(manifest.paths + kept.added().map { it.removePrefix("${manifest.root}/") })

/** The files of the safety copy of [key]'s save that hold saves of other games too, as a memory card does. */
private fun SyncRecords.cardsWith(key: GameKey): Set<String> {
    val others =
        games
            .filterKeys { it.pkg == key.pkg && it != key }
            .values
            .flatMap { it.snapshot.keys }
            .toSet()
    val kept = pendingPutBacks[key]?.let { KeptCopy(File(it)) }
    val theirs = kept?.others.orEmpty()
    val copied = kept?.whole()?.let { all -> all.paths.filter { "${all.root}/$it" !in theirs } }.orEmpty()
    // Of an Xbox drive, only the one game's part goes back.
    return copied.filter { it in others && it != XboxDriveImage.FILE }.map { it.substringAfterLast('/') }.toSet()
}

private val IOException.reason: String get() = message ?: javaClass.simpleName

/** These records with the game under [key] marked as half restored, also after a restore that ended with the app. */
private fun SyncRecords.withPutBackWaiting(key: GameKey): SyncRecords =
    games[key]?.let { game ->
        copy(games = games + (key to game.copy(errors = game.errors.copy(pull = PullRunner.INCOMPLETE))))
    } ?: this

/**
 * These records with nothing left to put back for the game under [key]. With [error], which is noted on
 * it, the files stay as the stopped restore left them, so sigil's word that it didn't finish counts.
 */
internal fun SyncRecords.withoutPutBack(
    key: GameKey,
    error: String? = null,
): SyncRecords =
    copy(
        pendingPutBacks = pendingPutBacks - key,
        unfinished = unfinished - key,
        putBackTrouble = putBackTrouble - key,
        sigilState = sigilState + listOfNotNull(unfinished[key]?.takeIf { error != null }?.let { it.key to it.state }),
        games = games[key]?.let { games + (key to it.copy(errors = it.errors.copy(pull = error))) } ?: games,
    )
