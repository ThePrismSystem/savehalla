package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlinx.serialization.Serializable

/** What is known of the games whose save is kept the same, by path, and what the player is asked or said. */
@Serializable
data class ShareRecords(
    val games: Map<String, SharedSave> = emptyMap(),
    val questions: Map<String, ShareQuestion> = emptyMap(),
    val answers: Map<String, ShareAnswer> = emptyMap(),
) {
    /** The emulators that have the same save of the game at [path], as last seen. */
    fun sharing(path: String): Set<String> {
        val save = games[path]
        return if (save == null || path in questions) {
            emptySet()
        } else {
            save.members.filterValues { it.version == save.version }.keys
        }
    }

    /** The [questions] that the player still has to answer, by the game's path. */
    fun openQuestions(settings: Settings): Map<String, ShareQuestion> =
        questions.filter { (path, question) ->
            path !in answers &&
                settings.sameSaves.keeps(path) &&
                question.choices.keys.count { it in settings.watched } > 1
        }
}

/**
 * The save with [hash] that the emulators of a game are to have. Each new one gets the next [version]. An emulator
 * in [members], by package, with an older version is still to get it. It was last played at [changedAtMs], while
 * the files of a copy have the time of the copy.
 */
@Serializable
data class SharedSave(
    val hash: String,
    val version: Int,
    val members: Map<String, Member> = emptyMap(),
    val changedAtMs: Long? = null,
)

/** An emulator's save as last seen: its [hash], its [files], and the shared [version] it was. */
@Serializable
data class Member(
    val hash: String,
    val files: Map<String, FileEntry>,
    val version: Int,
    val place: SavePlace = SavePlace(),
)

/** Where an emulator has a save: the [profile] it plays as and the real [folders] of the files. */
@Serializable
data class SavePlace(
    val profile: String = "",
    val folders: Set<String> = emptySet(),
) {
    /** Whether a save in [other] is another one than that here, and no newer state of it. */
    fun isElsewhere(other: SavePlace): Boolean =
        profile != other.profile ||
            (folders.isNotEmpty() && other.folders.isNotEmpty() && folders.none { it in other.folders })
}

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

/** The player chose the save of [pkg], when it had [hash], over those with the hashes in [over]. */
@Serializable
data class ShareAnswer(
    val pkg: String,
    val hash: String,
    val over: Set<String> = emptySet(),
)
