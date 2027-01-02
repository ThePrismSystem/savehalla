package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.FOLDER_SAVES
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.isOfOtherMaker
import io.github.theprismsystem.savehalla.core.files.Walked
import java.io.File
import java.io.IOException

/**
 * What a restore of [request]'s game must not write over in [pass]: a file that goes by another spelling, which
 * sigil takes for a missing one, and the save of another maker's game. Copies of those go in [folder].
 */
internal class RestoreGuards(
    private val pass: PullPass,
    private val request: CollectRequest,
    private val folder: File,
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
        if (request.game.platform !in FOLDER_SAVES && !isListed(at)) checkSpelling(path)
        if (request.game.isOfOtherMaker(at) && path !in others) {
            val copy = File(folder, "other-${others.size}").takeIf { pass.access.exists(path) }
            copy?.let { pass.access.copy(path, it) }
            others[path] = copy
        }
    }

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
                if ((other != null || around.truncated) && pass.access.exists(file)) refuse(name, other)
            }
            file = parent
        }
    }

    private fun refuse(
        name: String,
        other: String?,
    ) {
        val app = pass.run.definition.name
        val why =
            if (other == null) {
                "SaveHalla couldn't read every file in the save folder of $app, so it can't tell which file " +
                    "$name is. It wrote nothing."
            } else {
                "$app already has the file $other. Its name has other uppercase and lowercase letters than $name, so " +
                    "SaveHalla wrote nothing. Rename the file to $name, then sync again."
            }
        throw Unsafe(why).also { unsafe = it }
    }

    private suspend fun putOthersBack() =
        others.forEach { (path, copy) -> if (copy == null) pass.access.remove(path) else pass.access.write(path, copy) }
}
