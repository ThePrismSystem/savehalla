package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import kotlinx.serialization.Serializable

/** What is known of the games whose save is kept the same, by path, and what the player is asked or said. */
@Serializable
data class ShareRecords(
    val games: Map<String, SharedSave> = emptyMap(),
    val questions: Map<String, ShareQuestion> = emptyMap(),
    val answers: Map<String, ShareAnswer> = emptyMap(),
)

/**
 * The save with [hash] that the emulators of a game are to have. Each new one gets the next [version]. An emulator
 * in [members], by package, with an older version is still to get it.
 */
@Serializable
data class SharedSave(
    val hash: String,
    val version: Int,
    val members: Map<String, Member> = emptyMap(),
)

/** An emulator's save as last seen: its [hash], its [files], and the shared [version] it was. */
@Serializable
data class Member(
    val hash: String,
    val files: Map<String, FileEntry>,
    val version: Int,
)

/** The emulators with different saves of one game, by package. */
@Serializable
data class ShareQuestion(
    val choices: Map<String, ShareChoice>,
)

/** A save to choose, and when it last changed. */
@Serializable
data class ShareChoice(
    val hash: String,
    val changedAtMs: Long?,
)

/** The player chose the save of [pkg], when it had [hash]. */
@Serializable
data class ShareAnswer(
    val pkg: String,
    val hash: String,
)
