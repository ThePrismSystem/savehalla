package io.github.theprismsystem.savehalla.core.library

import kotlinx.serialization.Serializable

/** A game file in one of the player's game folders, with what was read from it. */
@Serializable
data class LocalGame(
    val path: String,
    val size: Long,
    val mtimeMs: Long,
    /** The sigil platform, or null when an extension several platforms share matched none. */
    val platform: String?,
    val identity: GameIdentity?,
    /** Null for a file over the hash limit until a match needs them. */
    val hashes: FileHashes?,
    /** A folder that is one game, such as an installed Vita app; it's never hashed. */
    val isFolder: Boolean = false,
)

@Serializable
data class LibraryIndex(
    val games: List<LocalGame>,
)
