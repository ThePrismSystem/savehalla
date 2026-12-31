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
)

/**
 * What rows go by beside their match: the [records] of the [watched] emulators, what [nameOf] calls each, and
 * where uploads stand.
 */
class RowNotes(
    val records: SyncRecords = SyncRecords(),
    val watched: Set<String> = emptySet(),
    val uploads: UploadRecords = UploadRecords(),
    val nameOf: (String) -> String = { it },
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
                val apps = definition.packages.filter { it in watched }.map { definition.names[it] ?: definition.name }
                val name = apps.distinct().joinToString(" and ").ifEmpty { definition.name }
                definition.platforms.forEach {
                    names.putIfAbsent(PlatformSlugs.canonical(it), name)
                }
            }
        return names
    }

    /** [emulators] names the emulator for each platform. A platform without one groups under its own name. */
    fun rows(
        games: List<LocalGame>,
        matches: Map<String, MatchResult>,
        emulators: Map<String, String>,
        notes: RowNotes = RowNotes(),
    ): List<GameRow> {
        val packages = notes.records.packagesByGame(notes.watched)
        return games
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
                val having = packages[game.path] ?: game.savedIn.filter { it in notes.watched }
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
                    )
                }
                notes.records
                    .bySave(game, having)
                    .ifEmpty { listOf(emptyList()) }
                    .map(row)
            }.sortedWith(compareBy<GameRow> { it.title.lowercase() }.thenBy { it.group.lowercase() })
    }
}
