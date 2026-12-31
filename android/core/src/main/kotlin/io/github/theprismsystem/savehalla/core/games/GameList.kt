package io.github.theprismsystem.savehalla.core.games

import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.upload.UploadNote
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import io.github.theprismsystem.savehalla.core.upload.noteFor

enum class GameFilter { ALL, NEEDS_ANSWER, NOT_IN_ROMM }

/**
 * A game with a save on the device or in RomM, under the emulator that plays its platform. [match] is null
 * before matching.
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
    /** While uploads are on, why the game or a part of it isn't in RomM yet. */
    val upload: UploadNote? = null,
)

/** What rows note beside their match: games RetroArch has no core for, and where uploads stand. */
data class RowNotes(
    val noCore: Set<String> = emptySet(),
    val uploads: UploadRecords = UploadRecords(),
    val leftOut: Map<String, LeftOut> = emptyMap(),
)

object GameList {
    /**
     * The emulator name for each platform by its [PlatformSlugs.canonical] slug, preferring emulators
     * that are [watched] when several play it.
     */
    fun emulatorNames(
        definitions: List<EmulatorDefinition>,
        watched: Set<String>,
    ): Map<String, String> {
        val names = LinkedHashMap<String, String>()
        definitions
            .sortedBy { definition -> definition.packages.none { it in watched } }
            .forEach { definition ->
                definition.platforms.forEach { names.putIfAbsent(PlatformSlugs.canonical(it), definition.name) }
            }
        return names
    }

    /** [emulators] names the emulator for each platform. A platform without one groups under its own name. */
    fun rows(
        games: List<LocalGame>,
        matches: Map<String, MatchResult>,
        emulators: Map<String, String>,
        notes: RowNotes = RowNotes(),
    ): List<GameRow> =
        games
            .map { game ->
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
                val emulator = emulators[PlatformSlugs.canonical(platform)] ?: platform
                GameRow(
                    game.path,
                    title,
                    emulator,
                    match,
                    // Playing it only helps when nothing else is in the way.
                    noCore = game.path in notes.noCore && game.path !in notes.leftOut,
                    leftOut = notes.leftOut[game.path],
                    upload = upload,
                )
            }.sortedWith(compareBy<GameRow> { it.group.lowercase() }.thenBy { it.title.lowercase() })

    /** The [rows] that [filter] shows. */
    fun filtered(
        rows: List<GameRow>,
        filter: GameFilter,
    ): List<GameRow> =
        when (filter) {
            GameFilter.ALL -> rows
            GameFilter.NEEDS_ANSWER -> rows.filter { it.match is MatchResult.Several }
            GameFilter.NOT_IN_ROMM -> rows.filter { it.match == MatchResult.NotInRomm }
        }
}
