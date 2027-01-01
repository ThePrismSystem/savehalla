package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.RommTime

/** When one side's latest save was made, and its latest save state, which is in [stateSlot]. Null for none. */
data class SaveTimes(
    val saveAtMs: Long? = null,
    val stateAtMs: Long? = null,
    val stateSlot: Int? = null,
)

/** What RomM listed for a game: how many [saves] this emulator can read, and when the newest came. */
data class RommCopies(
    val saves: Int,
    val saveAtMs: Long?,
    /** When each save state came, by its [RommState.version]. */
    val stateTimes: Map<String, Long> = emptyMap(),
) {
    companion object {
        /** [saves] newest first, and those of [states] made in [layout]. */
        fun of(
            saves: List<RommSave>,
            states: List<RommState>,
            layout: String?,
        ) = RommCopies(
            saves.size,
            saves.firstOrNull()?.let { RommTime.epochMs(it.updatedAt) },
            states
                .filter { layout == null || it.emulator == layout }
                .mapNotNull { state -> RommTime.epochMs(state.updatedAt)?.let { state.version to it } }
                .toMap(),
        )
    }
}

/** What is known of one game's saves beyond its row. */
data class GameDetails(
    val device: SaveTimes = SaveTimes(),
    val romm: SaveTimes = SaveTimes(),
    /** How many saves RomM keeps, once it was asked. */
    val kept: Int? = null,
    /** Where the save and the save states are, as [shownPath] writes paths. */
    val savePlaces: List<String> = emptyList(),
    val statePlaces: List<String> = emptyList(),
    /** The RomM slot the save went to. */
    val slot: String? = null,
    val emulatorVersion: String? = null,
    /** The core that plays the game, for an emulator that has several. */
    val core: String? = null,
    /** When a save or save state last went to RomM, or [cameDown] from it. */
    val lastSyncMs: Long? = null,
    val cameDown: Boolean = false,
    /** A sync has a record of the game, so what isn't in [device] isn't there. */
    val synced: Boolean = false,
) {
    companion object {
        /** From the game's [record], and from what RomM listed, where it was asked. */
        fun of(
            record: GameRecord?,
            copies: RommCopies?,
        ): GameDetails {
            if (record == null) {
                val states = copies?.stateTimes?.values?.maxOrNull()
                return GameDetails(romm = SaveTimes(copies?.saveAtMs, states), kept = copies?.saves)
            }
            val (states, saves) = record.snapshot.entries.partition { it.key in record.states }
            val latest = states.maxByOrNull { it.value.mtimeMs }
            // Without RomM's own time, that of the file it got.
            val sent =
                record.states.mapValues { (path, state) ->
                    state.version?.let { copies?.stateTimes?.get(it) }
                        ?: state.rommAtMs
                        ?: record.snapshot[path]?.mtimeMs
                }
            val known = record.states.values.map { it.version }
            // Another device's newer state, whose slot only a sync tells.
            val others =
                copies
                    ?.stateTimes
                    .orEmpty()
                    .filterKeys { it !in known }
                    .values
            val newest =
                (sent.map { (path, at) -> at to record.states.getValue(path).slot } + others.map { it to null })
                    .filter { it.first != null }
                    .maxByOrNull { it.first ?: 0 }
            val sentAt = record.sentAtMs
            val pulledAt = record.pulledAtMs
            return GameDetails(
                SaveTimes(
                    saves.maxOfOrNull { it.value.mtimeMs },
                    latest?.value?.mtimeMs,
                    latest?.let { record.states.getValue(it.key).slot },
                ),
                SaveTimes(
                    // A copy of another emulator's save went up as that one's, which isn't in [copies].
                    listOfNotNull(copies?.saveAtMs, record.syncedSaveAt?.let(RommTime::epochMs)).maxOrNull()
                        ?: record.inRommAtMs.takeIf { record.base != null },
                    newest?.first,
                    newest?.second,
                ),
                copies?.saves,
                record.savePlaces.ifEmpty { record.saveFolders.sorted() }.map(::shownPath),
                record.states
                    .mapNotNull { (path, state) -> state.folder?.let { "$it/${path.substringAfterLast('/')}" } }
                    .sorted()
                    .map(::shownPath),
                slot = record.slot,
                emulatorVersion = record.emulatorVersion,
                lastSyncMs = listOfNotNull(sentAt, pulledAt).maxOrNull(),
                cameDown = pulledAt != null && pulledAt >= (sentAt ?: 0),
                synced = true,
            )
        }

        private val CARD = Regex("^/storage/[0-9A-F]{4}-[0-9A-F]{4}/", RegexOption.IGNORE_CASE)

        /** [path] with its storage named the way a player knows it. */
        fun shownPath(path: String): String =
            when {
                path.startsWith("${PathTemplate.SHARED}/") ->
                    "Internal storage/" + path.removePrefix("${PathTemplate.SHARED}/")
                else -> path.replace(CARD, "SD card/")
            }
    }
}
