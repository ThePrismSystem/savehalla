package io.github.theprismsystem.savehalla.core.games

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.backup.packagesByGame
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.share.ShareRecords
import io.github.theprismsystem.savehalla.core.upload.UploadNote
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import io.github.theprismsystem.savehalla.core.upload.noteFor

/**
 * A game with a save on the device or in RomM, under the emulator [pkg] that has the save. A game that several
 * emulators have a save of has a row for each save, and with [sharesSave] the emulators of the row play the
 * same one. Without one that is known to, it's under an emulator of its
 * platform. [match] is null before matching.
 */
data class GameRow(
    val path: String,
    val title: String,
    val group: String,
    val match: MatchResult?,
    /** RetroArch has no core for it yet, so its saves wait until it's played there. */
    val noCore: Boolean = false,
    /** Why its saves can't be backed up, though the game is in RomM. */
    val leftOut: LeftOut? = null,
    /** How many cores could play the game, while the player has to tell which one does. */
    val cores: Int = 0,
    /** While uploads are on, why the game or a part of it isn't in RomM yet. */
    val upload: UploadNote? = null,
    val pkg: String? = null,
    val sharesSave: Boolean = false,
    /** What it's a game for, as [Consoles] has it. */
    val console: String = "",
    /** The game's own ID, where its file gives one. */
    val titleId: String = "",
    /** The emulators of the row, [pkg] first. */
    val packages: List<String> = emptyList(),
    /** RomM has a save of it, and this device has none. */
    val onlyInRomm: Boolean = false,
    /** What stopped the last sync of its emulator. */
    val stopped: String? = null,
    /** Another emulator can use this save. */
    val usable: Boolean = false,
    /** Why the save, which is kept the same, isn't in each of these emulators, by name. */
    val notCopied: Map<String, String> = emptyMap(),
    /** The emulators, by name, whose saves of it an earlier version kept the same, and this one doesn't. */
    val parted: List<String> = emptyList(),
)

/**
 * What rows go by beside their match: the [records] of the [watched] emulators, what [nameOf] calls each, and
 * where uploads stand. [shares] tells which emulators are kept at the same save.
 */
class RowNotes(
    val records: SyncRecords = SyncRecords(),
    val watched: Set<String> = emptySet(),
    val uploads: UploadRecords = UploadRecords(),
    val shares: ShareRecords = ShareRecords(),
    /** Whether another emulator can use the save that the game has in a package. */
    val usable: (LocalGame, String) -> Boolean = { _, _ -> false },
    val nameOf: (String) -> String = { it },
) {
    internal fun isUsable(
        game: LocalGame,
        having: List<String>,
    ) = having.isNotEmpty() && usable(game, having.first())

    internal fun parted(path: String): List<String> =
        shares.parted[path]
            ?.emulators
            .orEmpty()
            .filter { it in watched }
            .map(nameOf)
            .sorted()
            .takeIf { it.size > 1 }
            .orEmpty()

    internal fun notCopied(path: String) =
        shares.failures[path]
            .orEmpty()
            .filterKeys { it in watched }
            .mapKeys { nameOf(it.key) }
}

object GameList {
    /**
     * The emulator name for each platform by its [PlatformSlugs.canonical] slug: those of every app that plays it
     * and is [watched], else the name of the first that could.
     */
    fun emulatorNames(
        definitions: List<EmulatorDefinition>,
        watched: Set<String>,
    ): Map<String, String> =
        definitions
            .flatMap { definition -> definition.platforms.map { PlatformSlugs.canonical(it) to definition } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, players) ->
                val apps = players.distinct().flatMap { it.namesOf(watched) }.distinct()
                when (apps.size) {
                    0 -> players.first().name
                    1 -> apps.single()
                    else -> apps.dropLast(1).joinToString(", ") + " and " + apps.last()
                }
            }

    private fun EmulatorDefinition.namesOf(watched: Set<String>): List<String> =
        packages.filter { it in watched }.map { names[it] ?: name }

    /** [emulators] names the emulator for each platform. A platform without one groups under its own name. */
    fun rows(
        games: List<LocalGame>,
        matches: Map<String, MatchResult>,
        emulators: Map<String, String>,
        notes: RowNotes = RowNotes(),
    ): List<GameRow> {
        val packages = notes.records.packagesByGame(notes.watched)
        val away = games.filter { it.path !in packages && it.isAwayFor(notes.watched) }.map { it.path }.toSet()
        val romOf = { game: LocalGame -> (matches[game.path] as? MatchResult.Matched)?.rom?.id }
        val here = games.filter { it.path !in away }.mapNotNull(romOf).toSet()
        return games
            .filterNot { it.path !in packages && it.isOnlyInOthers(notes) }
            .filterNot { it.path !in packages && it.path !in away && it.hasNoSave(notes, matches[it.path]) }
            // Another file of a game whose save is here, or one that RomM has no save of any more.
            .filterNot { it.path in away && (romOf(it) in here || matches[it.path] == MatchResult.NotInRomm) }
            .flatMap { game ->
                val match = matches[game.path]
                val rom = (match as? MatchResult.Matched)?.rom
                val title = gameTitle(rom, game.path)
                val platform = game.platform.orEmpty()
                // A disc's tracks can still fail once RomM has the game.
                val upload =
                    notes.uploads
                        .noteFor(
                            game.path,
                        ).takeIf { match == MatchResult.NotInRomm || it is UploadNote.Failed }
                val having = packages[game.path] ?: notes.havingSaveOf(game, game.path in away)
                val row = { group: List<String> ->
                    val keys = group.map { GameKey(it, game.path) }
                    // While one emulator syncs the save they share, it's backed up.
                    val stays = keys.all { it in notes.records.leftOut || it in notes.records.noCore }
                    val leftOut = keys.firstNotNullOfOrNull { notes.records.leftOut[it] }.takeIf { stays }
                    val names = group.map(notes.nameOf).sortedBy { it.lowercase() }
                    GameRow(
                        game.path,
                        title,
                        names.joinToString(" + ").ifEmpty { emulators[PlatformSlugs.canonical(platform)] ?: platform },
                        match,
                        // Playing it only helps when nothing else is in the way.
                        noCore = stays && leftOut == null && keys.isNotEmpty(),
                        leftOut = leftOut,
                        upload = upload,
                        pkg = group.firstOrNull(),
                        sharesSave = group.size > 1,
                        console = Consoles.nameOf(game, rom),
                        titleId = game.titleId,
                        packages = group,
                        onlyInRomm = game.path in away,
                        cores = keys.firstNotNullOfOrNull { notes.records.coreQuestions[it] }?.size ?: 0,
                        stopped =
                            group.firstNotNullOfOrNull { pkg ->
                                notes.records.emulatorErrors[pkg]
                                    ?.takeIf { !it.ran }
                                    ?.message
                            },
                        usable = notes.isUsable(game, group),
                        notCopied = notes.notCopied(game.path),
                        parted = notes.parted(game.path),
                    )
                }
                notes.records
                    .bySave(game, having, notes.shares.sharing(game.path))
                    .ifEmpty { listOf(emptyList()) }
                    .map(row)
            }.sortedWith(compareBy<GameRow> { it.title.lowercase() }.thenBy { it.group.lowercase() })
    }
}

/** The watched emulators with a save of [game], or when it is [away] in RomM, the one that would get it. */
private fun RowNotes.havingSaveOf(
    game: LocalGame,
    away: Boolean,
): List<String> =
    if (away) {
        listOf(records.mostUsed(game.onlyInRomm.filter { it in watched }))
    } else {
        game.savedIn.filter {
            it in watched && it !in game.onlyInRomm && !records.hasNone(GameKey(it, game.path))
        }
    }

/** The last sync found no save of the game, and one that comes would still be found. */
private fun SyncRecords.hasNone(key: GameKey) = key in withoutSave && key !in noCore && key !in leftOut

/** The card that a sync found for the game in each watched emulator only has saves of others. */
private fun LocalGame.hasNoSave(
    notes: RowNotes,
    match: MatchResult?,
): Boolean {
    val playing = savedIn.filter { it in notes.watched }
    return playing.isNotEmpty() &&
        match is MatchResult.Matched &&
        playing.all { notes.records.hasNone(GameKey(it, path)) }
}

/** Only emulators that are off have a save of it. Another one would wait for a save that it never had. */
private fun LocalGame.isOnlyInOthers(notes: RowNotes): Boolean =
    notes.watched.isNotEmpty() && savedIn.isNotEmpty() && savedIn.none { it in notes.watched }

/** Every one of the [watched] emulators that play it lacks the save RomM has. */
private fun LocalGame.isAwayFor(watched: Set<String>): Boolean {
    val playing = savedIn.filter { it in watched }
    return playing.isNotEmpty() && playing.all { it in onlyInRomm }
}

/** The one of [packages] the player seems to play with: that with the most games, and not one never set up. */
private fun SyncRecords.mostUsed(packages: List<String>): String =
    packages.maxWith(compareBy({ it !in notSetUp }, { pkg -> games.keys.count { it.pkg == pkg } }))
