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
)

@Serializable
data class LibraryIndex(
    val games: List<LocalGame>,
)
