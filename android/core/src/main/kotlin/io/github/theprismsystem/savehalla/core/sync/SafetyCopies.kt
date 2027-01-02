package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.store.forceNames
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files

/**
 * One game's files as they were at [atMs], in [folder]. [paths] are relative to [root], the save root
 * then. [moved] are the files from outside it: the full path of each, by its name in the folder.
 */
data class SafetyCopy(
    val folder: File,
    val atMs: Long,
    val root: String,
    val paths: List<String>,
    val moved: Map<String, String> = emptyMap(),
    /** SaveHalla made it, and it is as SaveHalla left it. Other apps can change one that isn't private. */
    val trusted: Boolean = true,
    /** In the folder the player picked, not in SaveHalla's own. */
    val shared: Boolean = false,
) {
    /** The file names of the copied files. */
    val fileNames: List<String> get() = (paths + moved.values).map { it.substringAfterLast('/') }
}

/**
 * Copies of the files a pull is about to replace. Each pull has one folder, named by when it was
 * made. Copies are kept [keepMs], so a save that was replaced can still be put back.
 */
class SafetyCopies(
    private val dir: File,
    private val now: () -> Long,
    internal val ages: CopyAges,
    private val shared: SharedCopies? = null,
    /** Null keeps the copies for good. */
    private val keepMs: () -> Long? = { KEEP_MS },
) {
    /**
     * Copies [paths], relative to [root], with [copy] (which gets each file's full path) into a
     * new folder for [game]. Null when there is nothing to copy.
     */
    suspend fun keep(
        game: String,
        root: String,
        paths: List<String>,
        copy: suspend (String, File) -> Unit,
    ): File? = if (paths.isEmpty()) null else open(game, root, paths, copy).folder

    /** As [keep], but with a folder even for no files, for the note of what a restore writes. */
    internal suspend fun open(
        game: String,
        root: String,
        paths: List<String>,
        copy: suspend (String, File) -> Unit,
    ): KeptCopy {
        val folder = newFolder(game)
        val kept = KeptCopy(folder)
        var whole = false
        try {
            kept.describe(KeptCopy.Manifest(game, root, emptyList()))
            kept.add(paths.map { "$root/$it" }, copy)
            dir.forceNames()
            whole = true
        } finally {
            if (!whole) kept.discard()
        }
        return kept
    }

    /**
     * A new copy of the files [kept] holds and of those its restore added, as they are now. Those that
     * are gone are left out. Null when all are.
     */
    internal suspend fun again(
        kept: KeptCopy,
        exists: suspend (String) -> Boolean,
        copy: suspend (String, File) -> Unit,
    ): File? {
        val manifest = kept.manifest()
        val there = (manifest.origins.values + kept.added()).distinct().filter { exists(it) }
        if (there.isEmpty()) return null
        return copyOf(there, manifest.game, manifest.root, copy)
    }

    /** The copies kept of [game]'s files, newest first. */
    fun of(game: String): List<SafetyCopy> =
        (folders(dir) + folders(shared?.dir))
            .mapNotNull { (folder, atMs) -> describe(folder, atMs)?.takeIf { it.first == game }?.second }
            .sortedByDescending { it.atMs }

    /** The game of the copy in [folder], and the copy. Null when it isn't whole or holds nothing. */
    private fun describe(
        folder: File,
        atMs: Long,
    ): Pair<String, SafetyCopy>? {
        val kept = KeptCopy(folder)
        val isShared = folder.parentFile != dir
        return kept.whole()?.takeIf { it.origins.isNotEmpty() && it.staysInside }?.let {
            val trusted = shared?.trusts(kept, isShared) ?: true
            it.game to SafetyCopy(folder, atMs, it.root, it.paths, it.moved, trusted, isShared)
        }
    }

    /** As [SharedCopies.moveOut], for the copies that aren't in [pending]. */
    fun moveOut(pending: Set<String>): Boolean = shared?.moveOut(dir, pending, now()) == true

    /** As [SharedCopies.moveIn]. */
    internal fun moveIn(from: File) {
        shared?.moveIn(from, dir)
    }

    /**
     * [copy] in a folder below [temp], where no other app can change it between the check and the restore, and
     * it can't move meanwhile. Null when it isn't whole, or not [game]'s. The caller deletes the folder.
     */
    internal fun brought(
        copy: SafetyCopy,
        game: String,
        temp: File,
    ): SafetyCopy? {
        val into = File(temp, copy.folder.name).also { it.deleteRecursively() }
        val kept = KeptCopy(into)
        return try {
            copy.folder.copyRecursively(into, overwrite = true)
            kept.whole(read = true)?.takeIf { it.staysInside && it.game == game }?.let {
                val trusted = shared?.trusts(kept, copy.shared) ?: true
                copy.copy(folder = into, root = it.root, paths = it.paths, moved = it.moved, trusted = trusted)
            }
        } catch (_: IOException) {
            null
        }
    }

    /**
     * Deletes the copies [keepMs] old or older, unless they are kept for good. Their age is the time since a prune
     * first saw them, as [CopyAges] counts it, whatever the device's clock shows. Those in [pending] stay, as a
     * stopped restore still needs them. One from before a reset stays too: the player chose for how long back then.
     * A copy named with a time no clock should have shown gets the one of its age, so the list of
     * older saves keeps its order. One that is new here keeps its name for now: a restore can have begun since [pending]
     * was read, and it finds its copy by that name.
     */
    fun prune(pending: Set<String> = emptySet()) {
        val now = now()
        val known =
            (folders(dir) + folders(shared?.dir)).filter { (folder, _) ->
                shared?.made(KeptCopy(folder), isShared = folder.parentFile != dir) ?: true
            }
        // Also for copies kept for good, so their age is known once the player wants them kept no longer.
        val age = ages.of(known.map { it.first.name }, now)
        val keep = keepMs() ?: return
        known.filter { it.first.path !in pending }.forEach { (folder, atMs) ->
            val ageMs = age.getValue(folder.name)
            if (ageMs >= keep) {
                folder.deleteRecursively()
            } else if (ageMs >= IN_USE_MS && now >= EARLIEST && atMs !in EARLIEST..now) {
                val madeMs = maxOf(now - ageMs, EARLIEST)
                val named = freeName("$madeMs-${folder.name.substringAfter('-')}", folder.parentFile)
                if (folder.renameTo(named)) ages.rename(folder.name, named.name)
            }
        }
    }

    /** A new folder for [game]'s copy. Throws when it can't be made, as on a full or read-only card. */
    private fun newFolder(game: String): File {
        val base = "${now()}-${FileHasher.sha256(game.toByteArray()).take(NAME_HASH)}"
        Files.createDirectories(dir.toPath())
        for (n in 1..MAX_TRIES) {
            val folder = File(dir, if (n == 1) base else "$base-$n")
            try {
                return Files.createDirectory(folder.toPath()).toFile()
            } catch (_: FileAlreadyExistsException) {
                // Another copy of the same game in the same moment. Try the next name.
            }
        }
        throw IOException("Couldn't make a folder for the backup in $dir")
    }

    companion object {
        const val KEEP_MS = 30L * 24 * 60 * 60 * 1_000

        /** How long a copy stays private after it is made. The restore it is for notes it well before. */
        const val SETTLED_MS = 60_000L

        /** Far longer than a restore takes from its copy to the note of it. */
        private const val IN_USE_MS = 60L * 60 * 1_000

        /** The start of 2025, before SaveHalla existed: a clock that shows an earlier time isn't set yet. */
        const val EARLIEST = 1_735_689_600_000L
        private const val NAME_HASH = 12

        /** Names tried for one game's copies made in the same millisecond. */
        private const val MAX_TRIES = 100
    }
}

private val NAME = Regex("""(\d+)-[0-9a-f]{12}(-\d+)?""")

/** The folders of copies in [dir], each with the time in its name. Nothing else there is SaveHalla's. */
internal fun folders(dir: File?): List<Pair<File, Long>> =
    dir?.listFiles().orEmpty().mapNotNull { folder ->
        val time = NAME.matchEntire(folder.name)?.let { it.groupValues[1].toLongOrNull() }
        if (time != null && KeptCopy(folder).isDescribed) folder to time else null
    }

/** [base], or [base] with a number when [within] has one of that name. */
internal fun freeName(
    base: String,
    within: File,
): File =
    generateSequence(1) { it + 1 }
        .map { File(within, if (it == 1) base else "$base-$it") }
        .first { !it.exists() }

/** A new copy for [game] of the files at [paths], full paths, of which some can be outside [root]. */
internal suspend fun SafetyCopies.copyOf(
    paths: List<String>,
    game: String,
    root: String,
    copy: suspend (String, File) -> Unit,
): File {
    val now = open(game, root, emptyList(), copy)
    var whole = false
    try {
        now.add(paths, copy)
        whole = true
    } finally {
        if (!whole) now.discard()
    }
    return now.folder
}
