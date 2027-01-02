package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.files.withTemp
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Redirects
import java.io.File
import java.io.IOException

/**
 * Whether any of these files, by path, can hold a save. A device that loses power as a game saves can leave an empty
 * one, and a file with the console's clock holds none.
 */
internal fun Map<String, FileEntry>.holdSave(): Boolean = any { (path, file) -> canHoldSave(path, file) }

private fun canHoldSave(
    path: String,
    file: FileEntry,
) = file.size > 0 && !SaveLocator.CLOCK_FILE.matches(path)

/** Whether there are files here, none of which can hold a save. Whatever replaces them replaces no save. */
internal fun Map<String, FileEntry>.areEmpty(): Boolean = isNotEmpty() && !holdSave()

/** Whether the game at [path] has save files here with something in them. */
internal fun BackupPlan.holdsSave(path: String): Boolean = entries[path].orEmpty().holdSave()

/**
 * Notes that the game of [key] has no save on the device now, so the next one it makes is a new one. An answer about
 * the save from before doesn't count for that one. Its [files] count as unseen, or the next sync would take them for
 * the save last synced.
 */
internal fun JsonFileStore<SyncRecords>.noteNoSave(
    key: GameKey,
    romId: Int,
    files: Set<String>,
) = update { all ->
    val record = all.games[key].forRom(romId)?.takeIf { it.base != null }
    val none =
        record?.copy(
            saveMissing = true,
            snapshot = record.snapshot - files,
            errors = record.errors.copy(save = null),
        )
    all.copy(
        games =
            if (none ==
                null
            ) {
                all.games
            } else {
                all.games + (key to none)
            },
        answers = all.answers - ConflictKey(key),
    )
}

/**
 * Whether the last sync found files of a save that sigil can't read. They are noted as seen, but nothing has the save
 * in them, so nothing may replace it unasked.
 */
internal val GameRecord.isUnread: Boolean get() = errors.save?.startsWith(NOT_COLLECTED) == true

/**
 * Notes that the save of [key] that the player keeps can't be read from [files]. The answer then counts for these files
 * alone: what the game writes next can be its first real save.
 */
internal fun JsonFileStore<SyncRecords>.noteKeptUnread(
    key: GameKey,
    files: Map<String, FileEntry>,
) = update { all ->
    val kept = all.answers[ConflictKey(key)]?.takeIf { it.choice == Choice.KEEP_DEVICE }
    if (kept == null) {
        all
    } else {
        all.copy(answers = all.answers + (ConflictKey(key) to kept.copy(local = files, isUnread = true)))
    }
}

private fun SyncRecords.stateOf(
    emulator: EmulatorRun,
    target: GameTarget,
): ByteArray? = target.game.identity?.let { sigilStateFor(emulator.pkg, it, emulator.definition.layout) }

/** Reads saves with sigil without sending them. [copy] copies a file of the device into the scratch folder. */
internal class SaveLook(
    private val collector: SaveCollector,
    private val records: JsonFileStore<SyncRecords>,
    private val settings: () -> Settings,
    private val tempDir: File,
    private val copy: suspend (path: String, into: File) -> Unit,
) {
    /**
     * Compares [target]'s save with [remote] and the one last synced, and notes when there is none. [same] hears of one
     * that is equal to [remote].
     */
    suspend fun compare(
        emulator: EmulatorRun,
        plan: BackupPlan,
        target: GameTarget,
        remote: RommSave,
        same: (CollectResult.Collected) -> Unit,
    ): LocalSave {
        val base = records.read().stateOf(emulator, target)
        val result = collected(emulator, target)
        val found = noted(emulator, plan, target, base, result)
        val record = records.read().game(emulator.pkg, target.game.path).forRom(target.romId)
        return when {
            result !is CollectResult.Collected -> found
            result.contentHash == remote.contentHash -> LocalSave.SAME.also { same(result) }
            plan.isOlder(target, record, result, remote) -> LocalSave.AS_SYNCED
            else -> LocalSave.OTHER
        }
    }

    /** Whether the files of [target] hold no save, or one that can't be read. Notes when there is none. */
    suspend fun find(
        emulator: EmulatorRun,
        plan: BackupPlan,
        target: GameTarget,
    ): LocalSave {
        val base = records.read().stateOf(emulator, target)
        return noted(emulator, plan, target, base, collected(emulator, target))
    }

    /** Notes the synced games of [plan] whose files changed and hold no save now. */
    suspend fun noteNone(
        emulator: EmulatorRun,
        plan: BackupPlan,
    ) {
        val known = records.read().forPackage(emulator.pkg)
        plan.collect
            .filter { known[it.game.path].forRom(it.romId)?.base != null }
            .forEach { find(emulator, plan, it) }
    }

    /** Notes what a collect of [target] from sigil's state [base] gave. */
    private suspend fun noted(
        emulator: EmulatorRun,
        plan: BackupPlan,
        target: GameTarget,
        base: ByteArray?,
        result: CollectResult?,
    ): LocalSave {
        if (result is CollectResult.Collected) records.noteCard(emulator, target, result.unowned, hasSave = true)
        if (result !is CollectResult.NoSaves) return LocalSave.OTHER
        val isNone = isNone(emulator, plan, target)
        records.update { it.withVolumeSeen(emulator.pkg, target, emulator.definition.layout, base, result.state) }
        records.noteCard(emulator, target, result.unowned, hasSave = !isNone)
        if (isNone) {
            val files = plan.entries[target.game.path].orEmpty().keys
            records.noteNoSave(GameKey(emulator.pkg, target.game.path), target.romId, files)
        }
        return if (isNone) LocalSave.NO_SAVE else LocalSave.UNREAD
    }

    /**
     * Whether [target], in whose files sigil found no save, has none for certain. Each file of its own is empty, a
     * memory card without a save, or filled with one byte, as emulators make a new one, or has only the console's
     * clock. Anything else can be a save that can't be read. Sigil does read a card that all games share, and doesn't
     * write over what it has.
     */
    suspend fun isNone(
        emulator: EmulatorRun,
        plan: BackupPlan,
        target: GameTarget,
    ): Boolean =
        plan.entries[target.game.path]
            .orEmpty()
            .filter { (path, file) -> canHoldSave(path, file) && !SaveLocator.isSharedVolume(path) }
            .all { (path, file) -> isBlank(emulator, real(emulator, target, path), file) }

    private suspend fun isBlank(
        emulator: EmulatorRun,
        path: String,
        file: FileEntry,
    ): Boolean =
        collector.isBlankCard(emulator.definition.layout, emulator.saveRoot, path) ||
            (file.size <= LARGEST_CARD && isFilled(path))

    /** Whether the file at [path] has only 0x00 bytes, or only 0xFF. False for one that can't be read now. */
    private suspend fun isFilled(path: String): Boolean =
        tempDir.withTemp("blank") { file ->
            try {
                copy(path, file)
                file.isFilled()
            } catch (e: HelperUnavailable) {
                throw e
            } catch (_: IOException) {
                false
            }
        }

    /** Tells why sigil found no save in the files of [target]. */
    fun missedBy(
        emulator: EmulatorRun,
        target: GameTarget,
    ) = MissedSaves {
        collector.cardIds(emulator.definition.layout, emulator.saveRoot, real(emulator, target, it))
    }

    private fun real(
        emulator: EmulatorRun,
        target: GameTarget,
        path: String,
    ): String {
        val moved =
            target.game.identity
                ?.let(emulator::redirectsFor)
                .orEmpty()
        return Redirects(moved).real(emulator.saveRoot, path)
    }

    /** What sigil finds of [target]'s save now, or null for a game without an ID. Nothing is noted. */
    fun collected(
        emulator: EmulatorRun,
        target: GameTarget,
    ): CollectResult? =
        target.game.identity?.let { identity ->
            tempDir.withTemp("look-${emulator.definition.layout}-${target.romId}") { unit ->
                collector.collect(
                    emulator.collectRequest(target, identity, settings().profiles, records.read()),
                    unit,
                )
            }
        }

    private companion object {
        /** No emulator makes a larger memory card than one of 64 MB, with some bytes for error correction. */
        const val LARGEST_CARD = 80L * 1024 * 1024
    }
}

private val BLANK = setOf(0x00, 0xFF)

private fun File.isFilled(): Boolean =
    inputStream().buffered().use { bytes ->
        val first = bytes.read()
        first in BLANK && generateSequence { bytes.read().takeIf { it >= 0 } }.all { it == first }
    }
