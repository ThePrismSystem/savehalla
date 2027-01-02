package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SigilStateKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.UnfinishedRestore
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.TimeSource

/** What a restore calls with a file's full path before it writes or removes the file. */
internal typealias NoteWrite = suspend (path: String, isOthers: Boolean) -> Unit

/**
 * Replaces a game's save files so that whatever stops it partway, the files from before can go
 * back. They are copied first, and the copy is noted in the records before anything is written. A
 * restore that fails gets it written back at once. One cut off with the app gets it on the next
 * run.
 *
 * A long restore asks every [askEvery] whether the emulator is still closed or held, and goes back
 * when it isn't.
 */
internal class GuardedReplace(
    private val records: JsonFileStore<SyncRecords>,
    private val safety: SafetyCopies,
    private val putBacks: PutBacks,
    private val askEvery: Duration,
) {
    /**
     * Replaces [files], the game's files now, with what [write] puts there. [done] is what the records
     * become once it's in place.
     */
    suspend fun run(
        pass: PullPass,
        target: GameTarget,
        files: List<String>,
        done: (SyncRecords, RestoreResult.Restored) -> SyncRecords,
        write: suspend (NoteWrite) -> RestoreResult,
    ): PullOutcome {
        val kept =
            try {
                safety
                    .open(target.game.path, pass.run.saveRoot, files) { path, into -> pass.access.copy(path, into) }
                    .also { kept -> notePlaces(kept, kept.origins(), pass) }
            } catch (e: HelperUnavailable) {
                throw e
            } catch (e: IOException) {
                val message = "Couldn't back up the save before replacing it: ${e.message}"
                return records.failed(target, pass.run.pkg, message)
            }
        return if (pass.proceed()) {
            // Android can stop a sync at any time. This save is finished first, or its old files would go back later,
            // over what the player made since.
            withContext(NonCancellable) { replace(pass, target, kept, done, write) }
        } else {
            kept.discard()
            PullOutcome.Running
        }
    }

    /**
     * Notes each file in [kept] before it's written. A file there that isn't in the copy yet is copied
     * first, such as a memory card this game has no save on.
     */
    private inner class Writes(
        private val pass: PullPass,
        private val kept: KeptCopy,
    ) {
        val before = BeforeWrites(pass)
        private val placed = kept.origins().toSet()
        private val copied = kept.origins().map(pass.run::realPath).toSet()
        private val noted = HashSet<String>()
        private var asked = TimeSource.Monotonic.markNow()

        /** Whether the emulator started, or its hold ended, before the last file was written. */
        var stopped = false
            private set

        suspend fun note(
            path: String,
            isOthers: Boolean,
        ) {
            if (asked.elapsedNow() >= askEvery) {
                stopped = !pass.proceed()
                asked = TimeSource.Monotonic.markNow()
            }
            if (stopped) throw IOException("The emulator started")
            if (!noted.add(path)) return
            val there = pass.access.exists(path)
            if (there && pass.run.realPath(path) !in copied) {
                kept.add(listOf(path), pass.access::copy)
                before.note(listOf(path))
            }
            if (path !in placed) notePlaces(kept, listOf(path), pass)
            kept.noteWrite(path, added = !there, isOthers)
        }
    }

    private suspend fun replace(
        pass: PullPass,
        target: GameTarget,
        copy: KeptCopy,
        done: (SyncRecords, RestoreResult.Restored) -> SyncRecords,
        write: suspend (NoteWrite) -> RestoreResult,
    ): PullOutcome {
        val key = GameKey(pass.run.pkg, target.game.path)
        records.update { it.copy(pendingPutBacks = it.pendingPutBacks + (key to copy.folder.path)) }
        val writes = Writes(pass, copy)
        writes.before.note(copy.origins())
        return when (val result = written(writes, write)) {
            is RestoreResult.Restored -> {
                records.update { all -> done(all, result).let { it.copy(pendingPutBacks = it.pendingPutBacks - key) } }
                // With no files before it, the copy only held the note of what was written.
                if (copy.origins().isEmpty()) copy.discard()
                PullOutcome.Pulled
            }
            RestoreResult.Conflict -> PullOutcome.Conflict.also { untouched(copy, key) }
            is RestoreResult.Refused -> refused(pass, target, copy, result, writes)
        }
    }

    private suspend fun written(
        writes: Writes,
        write: suspend (NoteWrite) -> RestoreResult,
    ): RestoreResult =
        runCatching { write(writes::note) }
            .getOrElse { e ->
                // Left noted, so the next run puts the copy back.
                if (e is CancellationException || e is Error) throw e
                RestoreResult.Refused(Refusal.Io(e.message ?: e.javaClass.simpleName))
            }

    private suspend fun refused(
        pass: PullPass,
        target: GameTarget,
        kept: KeptCopy,
        result: RestoreResult.Refused,
        writes: Writes,
    ): PullOutcome {
        val pkg = pass.run.pkg
        val key = GameKey(pkg, target.game.path)
        val why = result.why
        val touched = why is Refusal.Io || kept.wrote
        // An emulator that started has the drive open. A save file is replaced whole, but a drive is changed in place.
        val waits = touched && pass.isOnDrive && !pass.proceed()
        if (waits || touched && putBacks.write(kept, pass.access) != null) {
            // Half restored, and the copy couldn't go back either: the next run puts it back first.
            putBacks.noteLeft(kept, pass.access)
            noteUnfinished(pass, target, why)
            records.failed(target, pkg, PullRunner.INCOMPLETE)
            return PullOutcome.Incomplete
        }
        val back = writes.before.putBack(kept)
        if (touched) {
            records.update { it.copy(pendingPutBacks = it.pendingPutBacks - key) }
            if (kept.origins().isEmpty()) kept.discard()
        } else {
            untouched(kept, key)
        }
        return when {
            writes.stopped -> PullOutcome.Running
            why is Refusal.PickProfile ->
                PullOutcome
                    .NeedsProfile(
                        why.profiles,
                    ).also { records.failed(target, pkg, why.message) }
            else -> records.failed(target, pkg, why.message).let { PullOutcome.Failed(why.message, back) }
        }
    }

    /** Keeps sigil's word that the restore didn't finish, for when the copy from before it is lost too. */
    private fun noteUnfinished(
        pass: PullPass,
        target: GameTarget,
        why: Refusal,
    ) {
        val state = (why as? Refusal.Io)?.state ?: return
        val identity = target.game.identity ?: return
        val key = SigilStateKey.of(pass.run.pkg, identity, pass.run.definition.layout)
        val unfinished = UnfinishedRestore(key, Base64.getEncoder().encodeToString(state))
        records.update { it.copy(unfinished = it.unfinished + (GameKey(pass.run.pkg, target.game.path) to unfinished)) }
    }

    /** Nothing was written, so the copy is of no use. */
    private fun untouched(
        kept: KeptCopy,
        key: GameKey,
    ) {
        records.update { it.copy(pendingPutBacks = it.pendingPutBacks - key) }
        kept.discard()
    }
}

private fun notePlaces(
    kept: KeptCopy,
    paths: List<String>,
    pass: PullPass,
) = CopyPlaces(kept.folder).note(paths.associateWith(pass.access::realPath))

/** Notes [message] as why [target]'s pull failed, or that of its state at [state]. */
internal fun JsonFileStore<SyncRecords>.failed(
    target: GameTarget,
    pkg: String,
    message: String,
    state: String? = null,
): PullOutcome {
    update { all ->
        all.withGame(target.game.path, target.romId, pkg) {
            it.copy(
                errors = if (state == null) it.errors.copy(pull = message) else it.errors.stateFailed(state, message),
            )
        }
    }
    return PullOutcome.Failed(message)
}

/**
 * Runs a [restore] the player asked for of the game at [key]. The player sees it fail, and no sync would try
 * it again and clear its error, so the game keeps the errors from before.
 */
internal suspend fun JsonFileStore<SyncRecords>.askedByPlayer(
    key: GameKey,
    restore: suspend () -> PullOutcome,
): PullOutcome {
    val before = read().games[key]
    val pulled = restore()
    if (pulled is PullOutcome.Failed || pulled is PullOutcome.NeedsProfile) {
        update { all ->
            // A game without a record had no error, and gets none.
            val games = if (before == null) all.games - key else all.games
            val kept = before?.errors ?: GameErrors()
            all.copy(games = games.mapValues { (of, now) -> if (of == key) now.copy(errors = kept) else now })
        }
    }
    return pulled
}
