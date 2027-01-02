package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.FOLDER_SAVES
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.isGciOfOtherMaker
import io.github.theprismsystem.savehalla.core.backup.isOfOtherMaker
import io.github.theprismsystem.savehalla.core.files.Walked
import java.io.File
import java.io.IOException

/**
 * What a restore of [request]'s game must not write over in [pass]: a file that goes by another spelling, which
 * sigil takes for a missing one, one that the look at the folder missed, and the save of another maker's game.
 * Copies of those go in [folder]. Nor are the files at the real paths [waiting], which still have to go back after
 * another restore stopped, and [namesakes], where this run restored the save of another game with the same ID.
 */
internal class RestoreGuards(
    private val pass: PullPass,
    private val request: CollectRequest,
    private val folder: File,
    private val waiting: Map<String, GameKey>,
    private val namesakes: Set<String>,
) {
    /** Thrown in place of a write. */
    private class Unsafe(
        message: String,
    ) : IOException(message)

    private val listing = request.listing.toSet()
    private val listed = HashMap<String, Walked?>()

    /** The files of another maker's game, by path, with a copy of each that was there. */
    private val others = LinkedHashMap<String, File?>()
    private var unsafe: Unsafe? = null

    /** The files written, by where the layout has them, with the path each is reached by. */
    val written = LinkedHashMap<String, String>()

    /** Runs [restore], which has to call [beforeWrite] before each write. */
    suspend fun over(restore: suspend () -> RestoreResult): RestoreResult =
        try {
            val result = runCatching { restore() }
            unsafe?.let { RestoreResult.Refused(Refusal.Unsafe(it.message.orEmpty())) }
                ?: result.getOrThrow().also { if (it is RestoreResult.Restored) putOthersBack() }
        } finally {
            others.values.forEach { it?.delete() }
        }

    /** Throws when nothing may be written at [path], the way to reach what the layout has at [at]. */
    suspend fun beforeWrite(
        at: String,
        path: String,
    ) {
        // After its first write, the file is the restore's own.
        if (written.put(at, path) != null) return
        pass.halfRestored(listOf(path), waiting)?.let(::refuse)
        if (path in namesakes) refuse(ONE_SAVE)
        val isOthers = isOthers(at)
        if (request.game.platform !in FOLDER_SAVES && !isListed(at)) {
            checkSpelling(path)
            if (!isOthers && pass.access.exists(path)) refuse(unseen(path.substringAfterLast('/')))
        }
        if (isOthers) {
            val copy = File(folder, "other-${others.size}").takeIf { pass.access.exists(path) }
            copy?.let { pass.access.copy(path, it) }
            others[path] = copy
        }
    }

    /** Whether the layout has the save of another maker's game at [at]. */
    fun isOthers(at: String): Boolean = request.game.isOfOtherMaker(at)

    /** Sigil has seen the file, so it writes there knowingly. */
    private fun isListed(at: String) =
        listOf(request.saveRoot, pass.run.saveRoot).any { at.startsWith("$it/") && at.removePrefix("$it/") in listing }

    /** Checks the name of the file and those of the folders around it, as a folder can be a memory card. */
    private suspend fun checkSpelling(path: String) {
        var file = path
        while (file.startsWith("${pass.run.saveRoot}/")) {
            val parent = file.substringBeforeLast('/')
            val name = file.substringAfterLast('/')
            val around = listed.getOrPut(parent) { pass.access.walk(parent, 1) }
            if (around != null && around.entries.none { it.path == name }) {
                val other = around.entries.firstOrNull { it.path.equals(name, ignoreCase = true) }?.path
                // Where letter case counts, the emulator looks for a file of its own.
                if ((other != null || around.truncated) && pass.access.exists(file)) refuse(otherName(name, other))
            }
            file = parent
        }
    }

    private val app get() = pass.run.definition.name

    private fun otherName(
        name: String,
        other: String?,
    ) = if (other == null) {
        "SaveHalla couldn't read every file in the save folder of $app, so it can't tell which file $name is. " +
            "It wrote nothing."
    } else {
        "$app already has the file $other. Its name has other uppercase and lowercase letters than $name, so " +
            "SaveHalla wrote nothing. Rename the file to $name, then sync again."
    }

    private fun unseen(name: String) =
        "SaveHalla didn't see the file $name when it read the save folder of $app. The file can have saves of other " +
            "games, so SaveHalla wrote nothing. Sync again."

    private fun refuse(why: String): Nothing = throw Unsafe(why).also { unsafe = it }

    private suspend fun putOthersBack() =
        others.forEach { (path, copy) -> if (copy == null) pass.access.remove(path) else pass.access.write(path, copy) }

    private companion object {
        const val ONE_SAVE =
            "Another game in RomM has the same ID and the same save file as this one. SaveHalla has just restored " +
                "that save, so it wrote nothing for this game."
    }
}

/**
 * The files of this copy to put back for [target], each by its name in the copy with its full path. Those of
 * the save root go below [root]. An earlier version
 * also kept the save of another maker's game with the same ID, and that one stays as it is.
 */
internal fun SafetyCopy.filesFor(
    target: GameTarget,
    root: String,
): Map<String, String> {
    val all = paths.associateWith { "$root/$it" } + moved
    return all.filterValues { !target.isGciOfOtherMaker(it) }
}

/**
 * The real paths of the files that still have to go back after stopped restores, apart from that of [key], each with
 * the game of that restore. Those of every emulator count, as two can save in one folder.
 */
internal fun SyncRecords.waitingFiles(key: GameKey? = null): Map<String, GameKey> =
    pendingPutBacks
        .filterKeys { it != key }
        .flatMap { (of, copy) -> KeptCopy(File(copy)).realFiles().map { it to of } }
        .toMap()

/**
 * The game whose restore left the file at [path] among those [waiting], or null. A copy of an earlier version only has
 * the path of the layout.
 */
internal fun SaveRootAccess.waitsFor(
    waiting: Map<String, GameKey>,
    path: String,
): GameKey? = waiting[path] ?: waiting[DocumentTree.real(realPath(path))]

/** Why nothing may be written at [paths], full paths, when one of them is among the files [waiting] to go back. */
internal fun PullPass.halfRestored(
    paths: Collection<String>,
    waiting: Map<String, GameKey>,
): String? =
    paths.firstOrNull { access.waitsFor(waiting, it) != null }?.let {
        "A restore of this or another game stopped partway, and SaveHalla first has to put " +
            "${it.substringAfterLast('/')} back. It tries that at each sync."
    }
