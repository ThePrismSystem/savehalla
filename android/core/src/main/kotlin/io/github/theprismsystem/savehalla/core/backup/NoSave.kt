package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.files.withTemp
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Redirects
import java.io.File

/** Whether any of these files has something in it. A device that loses power as a game saves can leave an empty one. */
internal fun Map<String, FileEntry>.holdSave(): Boolean = values.any { it.size > 0 }

/** Whether there are files here, all of them empty. Whatever replaces them replaces no save. */
internal fun Map<String, FileEntry>.areEmpty(): Boolean = isNotEmpty() && !holdSave()

/** Whether the game at [path] has save files here with something in them. */
internal fun BackupPlan.holdsSave(path: String): Boolean = entries[path].orEmpty().holdSave()

/**
 * Notes that the game of [key] has no save on the device now, so the next one it makes is a new one. An answer about
 * the save from before doesn't count for that one.
 */
internal fun JsonFileStore<SyncRecords>.noteNoSave(
    key: GameKey,
    romId: Int,
) = update { all ->
    val record = all.games[key].forRom(romId)?.takeIf { it.base != null }
    val noted = if (record == null) all.games else all.games + (key to record.copy(saveMissing = true))
    all.copy(games = noted, answers = all.answers - ConflictKey(key))
}

/** How the save on the device compares with one in RomM. */
enum class Compared {
    SAME,
    DIFFERENT,

    /** The files found for the game hold no save of it, such as a blank memory card. */
    NO_SAVE,
}

/** Reads saves with sigil without sending them. */
internal class SaveLook(
    private val collector: SaveCollector,
    private val records: JsonFileStore<SyncRecords>,
    private val settings: () -> Settings,
    private val tempDir: File,
) {
    /** Compares [target]'s save with [remote], and notes when there is none. [same] hears of one that is equal. */
    fun compare(
        emulator: EmulatorRun,
        plan: BackupPlan,
        target: GameTarget,
        remote: RommSave,
        same: (CollectResult.Collected) -> Unit,
    ): Compared {
        val result = collect(emulator, target)
        return when {
            result is CollectResult.Collected && result.contentHash == remote.contentHash -> {
                same(result)
                Compared.SAME
            }
            result is CollectResult.NoSaves && isNone(emulator, plan, target, result) -> {
                records.noteNoSave(GameKey(emulator.pkg, target.game.path), target.romId)
                Compared.NO_SAVE
            }
            else -> Compared.DIFFERENT
        }
    }

    /** Notes the synced games of [plan] whose files changed and hold no save now. */
    fun noteNone(
        emulator: EmulatorRun,
        plan: BackupPlan,
    ) {
        val known = records.read().forPackage(emulator.pkg)
        plan.collect.filter { known[it.game.path].forRom(it.romId)?.base != null }.forEach { target ->
            val result = collect(emulator, target)
            if (result is CollectResult.NoSaves && isNone(emulator, plan, target, result)) {
                records.noteNoSave(GameKey(emulator.pkg, target.game.path), target.romId)
            }
        }
    }

    /**
     * Whether [target] has no save, as sigil gave [result]. A card with saves of other games can be the wrong one, and
     * a save that names no game on a card of its own can be the game's. Then it isn't known.
     */
    fun isNone(
        emulator: EmulatorRun,
        plan: BackupPlan,
        target: GameTarget,
        result: CollectResult.NoSaves,
    ): Boolean {
        val own =
            plan.entries[target.game.path]
                .orEmpty()
                .filter { (path, file) -> file.size > 0 && !SaveLocator.isSharedVolume(path) }
                .keys
        return own.isEmpty() || (result.unowned.isEmpty() && missedBy(emulator, target).onCards(own) == null)
    }

    /** Tells why sigil found no save in the files of [target]. */
    fun missedBy(
        emulator: EmulatorRun,
        target: GameTarget,
    ): MissedSaves {
        val redirects =
            Redirects(
                target.game.identity
                    ?.let(emulator::redirectsFor)
                    .orEmpty(),
            )
        val root = emulator.saveRoot
        return MissedSaves { collector.cardIds(emulator.definition.layout, root, redirects.real(root, it)) }
    }

    private fun collect(
        emulator: EmulatorRun,
        target: GameTarget,
    ): CollectResult? {
        val identity = target.game.identity ?: return null
        val result =
            tempDir.withTemp("look-${emulator.definition.layout}-${target.romId}") { unit ->
                collector.collect(
                    emulator.collectRequest(target, identity, settings().profiles, records.read()),
                    unit,
                )
            }
        val unowned = (result as? CollectResult.Collected)?.unowned ?: (result as? CollectResult.NoSaves)?.unowned
        unowned?.let { records.noteCard(emulator, target, it, hasSave = result is CollectResult.Collected) }
        return result
    }
}
