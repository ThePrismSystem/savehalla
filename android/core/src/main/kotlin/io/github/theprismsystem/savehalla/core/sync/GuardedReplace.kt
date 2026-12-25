package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SigilStateKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.UnfinishedRestore
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.IOException
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException

/**
 * What a restore tells about each file before it writes it: the file's full path, and whether it's
 * [added] where there was none.
 */
internal typealias NoteWrite = (path: String, added: Boolean) -> Unit

/**
 * Replaces a game's save files so that whatever stops it partway, the files from before can go back.
 * They are copied first, and the copy is noted in the records before anything is written; a restore
 * that fails gets it written back at once, and one cut off with the app gets it on the next run.
 */
internal class GuardedReplace(
    private val records: JsonFileStore<SyncRecords>,
    private val safety: SafetyCopies,
    private val putBacks: PutBacks,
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
                safety.open(target.game.path, pass.run.saveRoot, files) { path, into -> pass.access.copy(path, into) }
            } catch (e: HelperUnavailable) {
                throw e
            } catch (e: IOException) {
                val message = "Couldn't copy the save before replacing it: ${e.message}"
                return records.failed(target, pass.run.pkg, message)
            }
        return if (pass.proceed()) {
            replace(pass, target, Kept(kept, files.isEmpty()), done, write)
        } else {
            kept.discard()
            PullOutcome.Running
        }
    }

    /** The copy of the files from before, or with [empty], only the note of what's written. */
    private class Kept(
        val copy: KeptCopy,
        val empty: Boolean,
    )

    private suspend fun replace(
        pass: PullPass,
        target: GameTarget,
        kept: Kept,
        done: (SyncRecords, RestoreResult.Restored) -> SyncRecords,
        write: suspend (NoteWrite) -> RestoreResult,
    ): PullOutcome {
        val copy = kept.copy
        val key = GameKey(pass.run.pkg, target.game.path)
        records.update { it.copy(pendingPutBacks = it.pendingPutBacks + (key to copy.folder.path)) }
        return when (val result = written(copy, write)) {
            is RestoreResult.Restored -> {
                records.update { all -> done(all, result).let { it.copy(pendingPutBacks = it.pendingPutBacks - key) } }
                // With no files before it, the copy only held the note of what was written.
                if (kept.empty) copy.discard()
                PullOutcome.Pulled
            }
            RestoreResult.Conflict -> PullOutcome.Conflict.also { untouched(copy, key) }
            is RestoreResult.Refused -> refused(pass, target, copy, result)
        }
    }

    private suspend fun written(
        kept: KeptCopy,
        write: suspend (NoteWrite) -> RestoreResult,
    ): RestoreResult =
        runCatching { write { path, added -> kept.noteWrite(path, added) } }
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
    ): PullOutcome {
        val pkg = pass.run.pkg
        val key = GameKey(pkg, target.game.path)
        val why = result.why
        val touched = why is Refusal.Io || kept.wrote
        if (touched && !putBacks.write(kept, pass.access)) {
            // Half restored, and the copy couldn't go back either: the next run puts it back first.
            putBacks.noteLeft(kept, pass.access)
            noteUnfinished(pass, target, why)
            records.failed(target, pkg, PullRunner.INCOMPLETE)
            return PullOutcome.Incomplete
        }
        if (touched) {
            records.update { it.copy(pendingPutBacks = it.pendingPutBacks - key) }
            if (kept.origins().isEmpty()) kept.discard()
        } else {
            untouched(kept, key)
        }
        val failed = records.failed(target, pkg, why.message)
        return if (why is Refusal.PickProfile) PullOutcome.NeedsProfile(why.profiles) else failed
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
