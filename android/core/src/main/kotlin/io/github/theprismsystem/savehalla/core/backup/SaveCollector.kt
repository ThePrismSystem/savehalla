package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import java.io.File

/**
 * Gathers a game's saves into the unit that goes to RomM; sigil on the device. Which files are the
 * game's is only known once they are read (a GameCube save names its game in its header), so
 * collecting is also how the saves are found.
 */
interface SaveCollector {
    /** Writes the game's unit to [into]. */
    fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult

    /**
     * The game IDs the saves on a memory card carry; none for a file that isn't a card. A card that
     * can't be read may hold any game's saves: one that can't be read right now throws IOException,
     * and one that won't read until it changes, such as a damaged card, throws [UnreadableCard].
     */
    fun cardIds(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): List<String>

    /** The folders under the save root the emulator writes saves into, relative to the root. */
    fun subdirs(layout: String): List<String>

    /** The emulator's user profiles, for layouts that have them; empty otherwise. */
    fun profiles(
        layout: String,
        saveRoot: String,
    ): List<String>
}

/** [listing] is the save root's files, relative to it; empty lets sigil list the root itself. */
data class CollectRequest(
    val game: GameIdentity,
    val layout: String,
    val contentPath: String,
    val saveRoot: String,
    val listing: List<String>,
    val options: Map<String, String>,
    val profile: String?,
    /** What the last upload of this platform and emulator left; null the first time. */
    val state: ByteArray?,
    /** Folders below the save root the emulator keeps elsewhere; sigil reads them where they are. */
    val redirects: Map<String, String> = emptyMap(),
    /** For a game of several discs, the ID of each. */
    val discIds: List<String> = emptyList(),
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
            discIds == other.discIds

    override fun hashCode(): Int =
        listOf(game, layout, contentPath, saveRoot, listing, options, profile, redirects, discIds).hashCode() *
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
        val identityHash: String,
        val change: SaveChange,
        /** Store it once the upload succeeded. */
        val state: ByteArray,
        val size: Long,
    ) : CollectResult {
        override fun equals(other: Any?): Boolean =
            other is Collected &&
                artifact == other.artifact &&
                contentHash == other.contentHash &&
                identityHash == other.identityHash &&
                change == other.change &&
                state.contentEquals(other.state) &&
                size == other.size

        override fun hashCode(): Int =
            listOf(artifact, contentHash, identityHash, change, state.contentHashCode(), size).hashCode()
    }

    data object NoSaves : CollectResult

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

/** A memory card that won't read until it changes, such as a damaged one; [reason] is why. */
class UnreadableCard(
    val reason: String,
) : Exception("The memory card can't be read ($reason)")
