package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.N64Rom
import java.io.File

/**
 * Gathers a game's saves into the unit that goes to RomM. On the device this is sigil. Which files
 * are the game's is only known once they are read (a GameCube save names its game in its header).
 * So collecting is also how the saves are found.
 */
interface SaveCollector {
    /** Writes the game's unit to [into]. */
    fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult

    /**
     * The game IDs the saves on a memory card carry. None for a file that isn't a card. A card that
     * can't be read may hold any game's saves, so it throws. One that can't be read right now
     * throws IOException. One that won't read until it changes, such as a damaged card, throws
     * [UnreadableCard].
     */
    fun cardIds(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): List<String>

    /**
     * Whether the file at [cardPath] is a memory card that can be read and has no save, whole or damaged. False when
     * that isn't certain.
     */
    fun isBlankCard(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): Boolean = false

    /** The folders under the save root the emulator writes saves into, relative to the root. */
    fun subdirs(layout: String): List<String>
}

/** [listing] is the save root's files, relative to it. If it is empty, sigil lists the root itself. */
data class CollectRequest(
    val game: GameIdentity,
    val layout: String,
    val contentPath: String,
    val saveRoot: String,
    val listing: List<String>,
    val options: Map<String, String>,
    val profile: String?,
    /** What the last upload of this platform and emulator left. Null the first time. */
    val state: ByteArray?,
    /** Folders below the save root the emulator keeps elsewhere. Sigil reads them where they are. */
    val redirects: Map<String, String> = emptyMap(),
    /** For a game of several discs, the ID of each. */
    val discIds: List<String> = emptyList(),
    /** The saves on a card that games share that the player said are this game's. */
    val claimed: List<String> = emptyList(),
    /** For Gopher64, what the game's saves are named from. Sigil has other names for them. */
    val n64: N64Rom? = null,
) {
    override fun equals(other: Any?): Boolean =
        other is CollectRequest &&
            game == other.game &&
            layout == other.layout &&
            contentPath == other.contentPath &&
            saveRoot == other.saveRoot &&
            listing == other.listing &&
            options == other.options &&
            profile == other.profile &&
            state.contentEqualsNullable(other.state) &&
            redirects == other.redirects &&
            discIds == other.discIds &&
            claimed == other.claimed &&
            n64 == other.n64

    override fun hashCode(): Int =
        listOf(
            game,
            layout,
            contentPath,
            saveRoot,
            listing,
            options,
            profile,
            redirects,
            discIds,
            claimed,
            n64,
        ).hashCode() *
            HASH_STEP +
            state.contentHashCode()

    private companion object {
        const val HASH_STEP = 31
    }
}

sealed interface CollectResult {
    data class Collected(
        val artifact: String,
        val contentHash: String,
        val change: SaveChange,
        /** Store it once the upload succeeded. */
        val state: ByteArray,
        /** As in [NoSaves]. */
        val unowned: List<String> = emptyList(),
    ) : CollectResult {
        override fun equals(other: Any?): Boolean =
            other is Collected &&
                artifact == other.artifact &&
                contentHash == other.contentHash &&
                change == other.change &&
                state.contentEquals(other.state) &&
                unowned == other.unowned

        override fun hashCode(): Int =
            listOf(artifact, contentHash, change, state.contentHashCode(), unowned).hashCode()
    }

    /** None are the game's. [unowned] are the names of saves on a volume games share that name no game. */
    data class NoSaves(
        val unowned: List<String> = emptyList(),
        /** As in [Collected]. Null from a collector that keeps none. */
        val state: ByteArray? = null,
    ) : CollectResult {
        override fun equals(other: Any?): Boolean =
            other is NoSaves && unowned == other.unowned && state.contentEqualsNullable(other.state)

        override fun hashCode(): Int = listOf(unowned, state.contentHashCode()).hashCode()
    }

    /** Sigil wouldn't collect. */
    data class Refused(
        val why: Refusal,
    ) : CollectResult
}

/** How the saves on the device compare with the last ones sigil synced for the game. */
enum class SaveChange {
    CHANGED,
    UNCHANGED,

    /**
     * They are the ones the last restore replaced, or that restore stopped partway. Sigil wants the
     * restore done again and nothing uploaded.
     */
    RESTORE_UNDONE,
}

private fun ByteArray?.contentEqualsNullable(other: ByteArray?): Boolean =
    if (this == null) other == null else other != null && contentEquals(other)

/** A memory card that won't read until it changes, such as a damaged one. [reason] is why. */
class UnreadableCard(
    val reason: String,
) : Exception("The memory card can't be read ($reason)")
