package io.github.theprismsystem.savehalla.core.games

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.upload.UploadNote
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import io.github.theprismsystem.savehalla.core.upload.noteFor

enum class GameFilter { ALL, NEEDS_ANSWER, NOT_IN_ROMM }

/** A game in the library, under the emulator that plays its platform. [match] is null before matching. */
data class GameRow(
    val path: String,
    val title: String,
    val group: String,
    val match: MatchResult?,
    /** RetroArch has no core for it yet, so its saves wait until it's played there. */
    val noCore: Boolean = false,
    /** For a game RomM lacks while uploads are on, why it isn't there yet. */
    val upload: UploadNote? = null,
)

/** What rows note beside their match: games RetroArch has no core for, and where uploads stand. */
data class RowNotes(
    val noCore: Set<String> = emptySet(),
    val uploads: UploadRecords = UploadRecords(),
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

    /** [emulators] names the emulator for each platform; a platform without one groups under its own name. */
    fun rows(
        index: LibraryIndex,
        matches: Map<String, MatchResult>,
        filter: GameFilter,
        emulators: Map<String, String>,
        notes: RowNotes = RowNotes(),
    ): List<GameRow> =
        index.games
            .map { game ->
                val match = matches[game.path]
                val rom = (match as? MatchResult.Matched)?.rom
                val title =
                    rom?.let { it.name ?: it.fsName } ?: game.path.substringAfterLast('/').substringBeforeLast('.')
                val platform = game.platform.orEmpty()
                val upload = notes.uploads.noteFor(game.path).takeIf { match == MatchResult.NotInRomm }
                val emulator = emulators[PlatformSlugs.canonical(platform)] ?: platform
                GameRow(game.path, title, emulator, match, game.path in notes.noCore, upload)
            }.filter { row ->
                when (filter) {
                    GameFilter.ALL -> true
                    GameFilter.NEEDS_ANSWER -> row.match is MatchResult.Several
                    GameFilter.NOT_IN_ROMM -> row.match == MatchResult.NotInRomm
                }
            }.sortedWith(compareBy<GameRow> { it.group.lowercase() }.thenBy { it.title.lowercase() })
}
