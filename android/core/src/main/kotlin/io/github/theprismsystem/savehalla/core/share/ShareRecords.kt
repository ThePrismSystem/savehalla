package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncedAs
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlinx.serialization.Serializable

/** What is known of the games whose save is kept the same, by path, and what the player is asked or said. */
@Serializable
data class ShareRecords(
    val games: Map<String, SharedSave> = emptyMap(),
    val questions: Map<String, ShareQuestion> = emptyMap(),
    val answers: Map<String, ShareAnswer> = emptyMap(),
    /** Why each emulator, by package, didn't get or give the save the last time. */
    val failures: Map<String, Map<String, String>> = emptyMap(),
    /** The emulators of games that an earlier version kept the same, though they can't use one another's saves. */
    val parted: Map<String, Parted> = emptyMap(),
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

    /** The [questions] that the player still has to answer, by the game's path, with the saves to choose from. */
    fun openQuestions(settings: Settings): Map<String, ShareQuestion> =
        questions
            .filterKeys { it !in answers && settings.sameSaves.keeps(it) }
            .mapValues { (_, asked) -> ShareQuestion(asked.choices.filterKeys { it in settings.watched }) }
            .filterValues { it.choices.size > 1 }
}

/**
 * These records without what is known of the games whose emulators can't share a save, as [canShare] says of two
 * packages. An earlier version copied saves between them. The player is told of that from [nowMs] on, for [TOLD_MS].
 */
internal fun ShareRecords.parting(
    nowMs: Long,
    canShare: (String, String) -> Boolean,
): ShareRecords {
    val together = { path: String ->
        games[path]?.members?.keys.orEmpty() + questions[path]?.choices?.keys.orEmpty()
    }
    val apart =
        (games.keys + questions.keys)
            .associateWith(together)
            .filterValues { all -> all.any { one -> all.any { it != one && !canShare(one, it) } } }
    val told = parted.filterValues { nowMs - it.atMs < TOLD_MS }
    if (apart.isEmpty() && told == parted) return this
    return copy(
        games = games - apart.keys,
        questions = questions - apart.keys,
        answers = answers - apart.keys,
        parted = told + apart.mapValues { Parted(it.value, nowMs) },
    )
}

/** The [emulators], by package, between which SaveHalla no longer copies the save of a game, since [atMs]. */
@Serializable
data class Parted(
    val emulators: Set<String>,
    val atMs: Long,
)

/** Two weeks. There is nothing to put right, so the player can't make the message go. */
internal const val TOLD_MS = 14L * 24 * 60 * 60 * 1000

/** What the player is told of each emulator in [ShareRecords.parted]. */
private const val OWN_KEYS =
    "It signs its saves with its own keys, so SaveHalla no longer copies saves between it and your other emulators. " +
        "If the game says that the save is damaged, restore an older save."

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
    val place: MemberPlace = MemberPlace(),
)

/** Where an emulator has a save: the [profile] it plays as and the real [folders] of the files. */
@Serializable
data class MemberPlace(
    val profile: String = "",
    val folders: Set<String> = emptySet(),
) {
    /** Whether a save in [other] is another one than that here, and no newer state of it. */
    fun isElsewhere(other: MemberPlace): Boolean =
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

/**
 * These records, with each save in [seen] that came from RomM counted as the shared one when an emulator that has
 * the shared one is in [synced] with that save of RomM too.
 */
internal fun ShareRecords.withPulled(
    seen: Map<String, Map<String, SeenSave>>,
    synced: SyncRecords,
): ShareRecords {
    val inRomm = { pkg: String, path: String, files: Map<String, FileEntry> ->
        val game = synced.game(pkg, path)
        // A copy that is still to go up has the files of the new save, and RomM's hash of the one before.
        val isSent = game?.copyOf == null && game?.putBackHere != true
        val isSynced = isSent && files.isNotEmpty() && files.all { (file, entry) -> game?.snapshot?.get(file) == entry }
        SyncedAs.of(game)?.base.takeIf { isSynced }
    }
    return copy(
        games =
            games.mapValues { (path, shared) ->
                val current = shared.members.filterValues { it.version == shared.version }
                val bases = current.mapNotNull { (pkg, member) -> inRomm(pkg, path, member.files) }
                seen.entries.filter { it.key !in current }.fold(shared) { now, (pkg, saves) ->
                    val save = saves[path]?.takeIf { inRomm(pkg, path, it.files) in bases }
                    if (save == null) now else now.reached(pkg, save)
                }
            },
    )
}

/**
 * These records after a run that had each of [looks], by package, and made copies with these [outcomes]. What was
 * told of an emulator that is [on] and wasn't looked at stays.
 */
internal fun ShareRecords.failing(
    looks: Map<String, Look>,
    outcomes: Map<String, Map<String, CopyOutcome>>,
    same: SameSaves,
    on: Set<String>,
): ShareRecords {
    val hidden =
        looks.flatMap { (pkg, look) ->
            val paths = games.filter { (path, save) -> pkg in save.members && path !in look.saves }.keys
            paths.mapNotNull { path -> look.problem?.let { Triple(path, pkg, it) } } +
                look.unread.map { (path, why) -> Triple(path, pkg, why) }
        }
    val failed =
        outcomes.flatMap { (pkg, games) ->
            games.mapNotNull { (path, outcome) ->
                (outcome as? CopyOutcome.Failed)?.let { Triple(path, pkg, it.message) }
            }
        }
    val kept =
        failures.flatMap { (path, those) ->
            those.filterKeys { it !in looks && it in on }.map { (pkg, why) -> Triple(path, pkg, why) }
        }
    val apart =
        parted.flatMap { (path, those) ->
            those.emulators.filter { it in on }.map { Triple(path, it, OWN_KEYS) }
        }
    val all = (kept + hidden + failed + apart).filter { same.keeps(it.first) }
    return copy(failures = all.groupBy { it.first }.mapValues { (_, of) -> of.associate { it.second to it.third } })
}
