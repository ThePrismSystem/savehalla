package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SyncedAs
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.backup.collectRequest
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.waitsForSource
import io.github.theprismsystem.savehalla.core.files.withTemp
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.LaunchGlances
import io.github.theprismsystem.savehalla.core.launch.holding
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.core.sync.PullRunner
import io.github.theprismsystem.savehalla.core.sync.SaveFiles
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.Versions
import io.github.theprismsystem.savehalla.core.sync.askedByPlayer
import io.github.theprismsystem.savehalla.core.sync.pullPass
import java.io.File
import java.io.IOException

/** Opens one emulator at a time. A session of the helper reaches the folders of one emulator only. */
interface ShareTools {
    /** Runs [block] with [pkg]'s saves in reach. Throws IOException when the helper can't give them. */
    suspend fun <T> with(
        pkg: String,
        block: suspend (ShareSide) -> T,
    ): T
}

/** No emulator can be reached now. This says nothing about one of them or its games. */
class OutOfReach(
    message: String,
) : IOException(message)

/** A save as one file, as sigil collects it, with the [name] and [hash] it gave. */
class SharedUnit(
    val file: File,
    val name: String,
    val hash: String,
    val layout: String,
    /** What RomM has it as, once it went up or came down. */
    val synced: SyncedAs? = null,
)

/** An emulator's save of a game: its [hash], or null without one. */
class SeenSave(
    val hash: String?,
    val files: Map<String, FileEntry>,
    val layout: String,
    val platform: String?,
    val place: MemberPlace = MemberPlace(),
    /** It was made after the last one was gone from the device. */
    val afterGone: Boolean = false,
) {
    val changedAtMs: Long? get() = files.changedAtMs()
}

/**
 * What an emulator has: the [saves] by the game's path, why each of the [unread] ones can't be read, and the
 * [problem] that hides the others.
 */
class Look(
    val saves: Map<String, SeenSave>,
    val unread: Map<String, String> = emptyMap(),
    val problem: String? = null,
)

/** The [units] to copy, and why there is none of the [failed] games, by path. */
class Taken(
    val units: Map<String, SharedUnit>,
    val failed: Map<String, CopyOutcome>,
)

/**
 * What a run saw in one emulator: [seen] gives a game's files by its path, or null when it didn't look. [written] is
 * what the run changed there since, as the games of one memory card share its file.
 */
class TargetFiles(
    val seen: (path: String) -> Map<String, FileEntry>? = { null },
    val written: MutableMap<String, FileEntry> = HashMap(),
) {
    /** These [files] as the run left them. */
    fun now(files: Map<String, FileEntry>) = files.mapValues { (file, was) -> written[file] ?: was }
}

/** The [TargetFiles] of each emulator in one run. [seen] gives a game's files by package and path. */
class RunFiles(
    private val seen: (pkg: String, path: String) -> Map<String, FileEntry>?,
) {
    private val written = HashMap<String, MutableMap<String, FileEntry>>()

    fun of(pkg: String) = TargetFiles({ seen(pkg, it) }, written.getOrPut(pkg) { HashMap() })
}

/** What became of one copy. */
sealed interface CopyOutcome {
    data object Copied : CopyOutcome

    /** The emulator runs, so its save stays as it is. */
    data object Open : CopyOutcome

    /** The emulator to copy from has no save of the game. */
    data object NoSave : CopyOutcome

    /** The emulator's save changed since it was looked at, so it stays. */
    data object Changed : CopyOutcome

    /**
     * No copy was made, or a part of it. The save that was there is as it was, or the next sync puts it back.
     */
    data class Failed(
        val message: String,
    ) : CopyOutcome
}

/**
 * One emulator's saves, within a session of the helper. [running] says whether the emulator is open, and is told
 * whether a save is to be written next.
 */
class ShareSide(
    private val pkg: String,
    private val puller: PullRunner,
    private val collector: SaveCollector,
    private val access: SaveRootAccess,
    private val running: suspend (toWrite: Boolean) -> Boolean,
    private val glance: suspend () -> LaunchGlances,
) {
    /**
     * The save of each game that [wanted] takes, or null while the emulator runs. A save whose files are those in
     * [known] isn't read again.
     */
    suspend fun look(
        known: Map<String, Member>,
        wanted: (path: String) -> Boolean,
    ): Look? {
        if (running(false)) return null
        val glances = glance()
        val saves = HashMap<String, SeenSave>()
        val unread = HashMap<String, String>()
        glances.seen.forEach { glance ->
            glance.targets.filter { wanted(it.game.path) }.forEach { target ->
                val path = target.game.path
                val files = glance.plan.entries[path].orEmpty()
                val place = placeOf(glance, target, files.keys)
                val before = known[path]?.takeIf { it.files == files && !it.place.isElsewhere(place) }
                val read = if (before == null) read(glance, path) else Read(before.hash)
                if (read?.refused != null) {
                    unread[path] = read.refused
                } else if (read != null) {
                    val game = puller.records.read().game(pkg, path)
                    val layout = glance.run.definition.layout
                    val gone = game?.saveMissing == true
                    saves[path] = SeenSave(read.hash, files, layout, target.game.platform, place, gone)
                }
            }
        }
        // Started meanwhile, it could have written half a save.
        return if (running(false)) null else Look(saves, unread, glances.problem)
    }

    private fun placeOf(
        glance: LaunchGlance,
        target: GameTarget,
        paths: Set<String>,
    ) = MemberPlace(
        puller.settings().profileOf(pkg, glance.run.profile).orEmpty(),
        glance.run.foldersOf(target, paths),
    )

    private class Read(
        val hash: String?,
        val refused: String? = null,
    )

    private fun read(
        glance: LaunchGlance,
        path: String,
    ): Read? {
        val result = puller.environment.tempDir.withTemp("look.unit") { collect(glance, path, it) }
        return when (result) {
            is CollectResult.Collected -> Read(result.contentHash)
            is CollectResult.NoSaves -> Read(null)
            is CollectResult.Refused -> Read(null, result.why.message)
            null -> null
        }
    }

    private fun collect(
        glance: LaunchGlance,
        path: String,
        into: File,
    ): CollectResult? {
        val target = glance.targetOf(path)
        val identity = target?.game?.identity
        return when {
            identity == null -> null
            glance.plan.entries[path].isNullOrEmpty() -> CollectResult.NoSaves()
            else -> collector.collect(requestFor(glance, target, identity), into)
        }
    }

    private fun requestFor(
        glance: LaunchGlance,
        target: GameTarget,
        identity: GameIdentity,
    ): CollectRequest = glance.run.collectRequest(target, identity, puller.settings().profiles, puller.records.read())

    /** Why the game at [path] isn't in [glances], if that is known. */
    private fun whyMissing(
        glances: LaunchGlances,
        path: String,
    ): String? =
        // A glance leaves out a game whose last restore stopped partway.
        if (GameKey(pkg, path) in puller.records.read().pendingPutBacks || glances.isHalfRestored(path)) {
            PullRunner.INCOMPLETE
        } else {
            glances.problem
        }

    /** Collects the saves of [paths] into [folder]. A game without one isn't in the answer. */
    suspend fun take(
        paths: Collection<String>,
        folder: File,
    ): Taken {
        val none = Taken(emptyMap(), emptyMap())
        if (running(false)) return none
        val glances = glance()
        folder.mkdirs()
        val units = HashMap<String, SharedUnit>()
        val failed = HashMap<String, CopyOutcome>()
        paths.forEachIndexed { i, path ->
            val file = File(folder, "$i.unit")
            val from = glances.seen.holding(path)
            when (val taken = from?.let { collect(it, path, file) }) {
                is CollectResult.Collected -> units[path] = unitOf(from, path, file, taken)
                is CollectResult.Refused -> failed[path] = CopyOutcome.Failed(taken.why.message)
                else -> if (from == null) whyMissing(glances, path)?.let { failed[path] = CopyOutcome.Failed(it) }
            }
        }
        return if (running(false)) none else Taken(units, failed)
    }

    private fun unitOf(
        from: LaunchGlance,
        path: String,
        file: File,
        taken: CollectResult.Collected,
    ): SharedUnit {
        val record = puller.records.read().game(pkg, path)
        val waits = from.plan.collect.any { it.game.path == path }
        val synced = if (waits || record.waitsForSource(changed = false)) null else SyncedAs.of(record)
        return SharedUnit(file, taken.artifact, taken.contentHash, from.run.definition.layout, synced)
    }

    /**
     * Puts each of [units], by the game's path, in place of the emulator's save. The save from before is kept.
     * [same] says that the games are kept the same, so that RomM has one save for both emulators. A save whose
     * files are no longer those in [known] stays.
     */
    suspend fun give(
        units: Map<String, SharedUnit>,
        same: Boolean = false,
        known: TargetFiles = TargetFiles(),
    ): Map<String, CopyOutcome> {
        if (running(true)) return units.mapValues { CopyOutcome.Open }
        val glances = glance()
        return units.mapValues { (path, unit) ->
            val at = glances.seen.holding(path)
            val target = at?.targetOf(path)
            val here =
                known.now(
                    at
                        ?.plan
                        ?.entries
                        ?.get(path)
                        .orEmpty(),
                )
            when {
                at == null || target == null -> CopyOutcome.Failed(whyMissing(glances, path) ?: NOT_FOUND)
                unit.layout !in familyOf(at, target) -> CopyOutcome.Failed(OTHER_FORMAT)
                (known.seen(path)?.let(known::now) ?: here) != here -> CopyOutcome.Changed
                else ->
                    put(at, target, unit, here, same).also {
                        if (it == CopyOutcome.Copied) {
                            glance().seen.mapNotNull { now -> now.plan.entries[path] }.forEach(known.written::putAll)
                        }
                    }
            }
        }
    }

    private suspend fun put(
        at: LaunchGlance,
        target: GameTarget,
        unit: SharedUnit,
        here: Map<String, FileEntry>,
        same: Boolean,
    ): CopyOutcome {
        val pass = at.run.pullPass(access) { !running(true) }
        // In two-way sync, emulators with one layout share their saves in RomM anyway.
        val oneInRomm = puller.settings().mode == SyncMode.TWO_WAY && unit.layout == at.run.definition.layout
        val synced = unit.synced?.takeIf { same || oneInRomm }
        return puller.records
            .askedByPlayer(GameKey(pkg, target.game.path)) {
                puller.restoreUnit(pass, target, unit, SaveFiles(here), synced)
            }.toCopy()
    }
}

private fun familyOf(
    seen: LaunchGlance,
    target: GameTarget,
) = SaveFamilies.layoutsWith(seen.run.definition.layout, target.game.platform.orEmpty())

/** What the player hears of a copy that ended as this. */
internal fun PullOutcome.toCopy(): CopyOutcome =
    when (this) {
        PullOutcome.Pulled -> CopyOutcome.Copied
        PullOutcome.Running -> CopyOutcome.Open
        is PullOutcome.Failed -> CopyOutcome.Failed(reason)
        is PullOutcome.Retry -> CopyOutcome.Failed(reason)
        is PullOutcome.NeedsProfile -> CopyOutcome.Failed(Versions.PICK_PROFILE)
        PullOutcome.Incomplete -> CopyOutcome.Failed(PullRunner.INCOMPLETE)
        PullOutcome.Conflict, PullOutcome.SignedOut -> CopyOutcome.Changed
    }

private const val NOT_FOUND =
    "SaveHalla can't tell yet where this emulator keeps the save. Play the game in it once, then try again."
private const val OTHER_FORMAT = "The emulator plays this game with a core that can't use this save."
