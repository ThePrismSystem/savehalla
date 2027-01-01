package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SyncedAs
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.backup.claimedBy
import io.github.theprismsystem.savehalla.core.backup.collectRequest
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.sigilStateFor
import io.github.theprismsystem.savehalla.core.backup.waitsForSource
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
import io.github.theprismsystem.savehalla.core.sync.askedByPlayer
import io.github.theprismsystem.savehalla.core.sync.pullPass
import java.io.File

/** Opens one emulator at a time. A session of the helper reaches the folders of one emulator only. */
interface ShareTools {
    /** Runs [block] with [pkg]'s saves in reach. Throws IOException when the helper can't give them. */
    suspend fun <T> with(
        pkg: String,
        block: suspend (ShareSide) -> T,
    ): T
}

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
    val place: SavePlace = SavePlace(),
    /** It was made after the last one was gone from the device. */
    val afterGone: Boolean = false,
) {
    val changedAtMs: Long? get() = files.changedAtMs()
}

/** What became of one copy. */
sealed interface CopyOutcome {
    data object Copied : CopyOutcome

    /** The emulator runs, so its save stays as it is. */
    data object Open : CopyOutcome

    /** The emulator to copy from has no save of the game. */
    data object NoSave : CopyOutcome

    /** The save is as it was. */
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
     * The save of each game that [wanted] takes by path, or null while the emulator runs. A save whose files are
     * those in [known] isn't read again. A game whose save can't be read is left out.
     */
    suspend fun look(
        known: Map<String, Member>,
        wanted: (path: String) -> Boolean,
    ): Map<String, SeenSave>? {
        if (running(false)) return null
        val seen =
            glance().seen.flatMap { glance ->
                glance.targets.filter { wanted(it.game.path) }.mapNotNull { target ->
                    val path = target.game.path
                    val files = glance.plan.entries[path].orEmpty()
                    val place = placeOf(glance, target, files.keys)
                    val before = known[path]?.takeIf { it.files == files && !it.place.isElsewhere(place) }
                    val read = if (before == null) read(glance, path) else Read(before.hash)
                    read?.let {
                        val gone =
                            puller.records
                                .read()
                                .game(pkg, path)
                                ?.saveMissing == true
                        val layout = glance.run.definition.layout
                        path to SeenSave(it.hash, files, layout, target.game.platform, place, gone)
                    }
                }
            }
        // Started meanwhile, it could have written half a save.
        return if (running(false)) null else seen.toMap()
    }

    private fun placeOf(
        glance: LaunchGlance,
        target: GameTarget,
        paths: Set<String>,
    ) = SavePlace(
        puller.settings().profileOf(pkg, glance.run.profile).orEmpty(),
        glance.run.foldersOf(target, paths),
    )

    private class Read(
        val hash: String?,
    )

    private fun read(
        glance: LaunchGlance,
        path: String,
    ): Read? {
        val unit = File(puller.environment.tempDir.apply { mkdirs() }, "look.unit")
        return try {
            when (val result = collect(glance, path, unit)) {
                is CollectResult.Collected -> Read(result.contentHash)
                is CollectResult.NoSaves -> Read(null)
                is CollectResult.Refused, null -> null
            }
        } finally {
            unit.delete()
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
    ): CollectRequest {
        val records = puller.records.read()
        val layout = glance.run.definition.layout
        val state = records.sigilStateFor(pkg, identity, layout)
        val claimed = records.claimedBy(pkg, layout, target.game.path)
        return glance.run.collectRequest(target, identity, puller.settings().profiles, state, claimed)
    }

    /** Collects the saves of [paths] into [folder]. A game without one isn't in the answer. */
    suspend fun take(
        paths: Collection<String>,
        folder: File,
    ): Map<String, SharedUnit> {
        if (running(false)) return emptyMap()
        val seen = glance().seen
        folder.mkdirs()
        val units =
            paths.withIndex().mapNotNull { (i, path) ->
                val file = File(folder, "$i.unit")
                val from = seen.holding(path)
                val taken = from?.let { collect(it, path, file) } as? CollectResult.Collected
                taken?.let { path to unitOf(from, path, file, it) }
            }
        return if (running(false)) emptyMap() else units.toMap()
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
     * [same] says that the games are kept the same, so that RomM has one save for both emulators.
     */
    suspend fun give(
        units: Map<String, SharedUnit>,
        same: Boolean = false,
    ): Map<String, CopyOutcome> {
        if (running(true)) return units.mapValues { CopyOutcome.Open }
        val glances = glance()
        return units.mapValues { (path, unit) ->
            val seen = glances.seen.holding(path)
            val target = seen?.targetOf(path)
            if (seen == null || target == null) {
                CopyOutcome.Failed(glances.problem ?: NOT_FOUND)
            } else if (unit.layout !in familyOf(seen, target)) {
                CopyOutcome.Failed(OTHER_FORMAT)
            } else {
                val here = SaveFiles(seen.plan.entries[path].orEmpty())
                val pass = seen.run.pullPass(access) { !running(true) }
                // In two-way sync, emulators with one layout share their saves in RomM anyway.
                val oneInRomm =
                    puller.settings().mode == SyncMode.TWO_WAY && unit.layout == seen.run.definition.layout
                val synced = unit.synced?.takeIf { same || oneInRomm }
                puller.records
                    .askedByPlayer(GameKey(pkg, path)) { puller.restoreUnit(pass, target, unit, here, synced) }
                    .toCopy()
            }
        }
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
        is PullOutcome.NeedsProfile -> CopyOutcome.Failed(PICK_PROFILE)
        PullOutcome.Incomplete -> CopyOutcome.Failed(PullRunner.INCOMPLETE)
        PullOutcome.Conflict, PullOutcome.SignedOut -> CopyOutcome.Failed(CHANGED)
    }

private const val NOT_FOUND =
    "SaveHalla can't tell yet where this emulator keeps the save. Play the game in it once, then try again."
private const val OTHER_FORMAT = "The emulator plays this game with a core that can't use this save."
private const val PICK_PROFILE = "Pick a profile for this emulator under Emulators, then try again."
private const val CHANGED = "The save changed meanwhile, so it wasn't replaced. Try again."
