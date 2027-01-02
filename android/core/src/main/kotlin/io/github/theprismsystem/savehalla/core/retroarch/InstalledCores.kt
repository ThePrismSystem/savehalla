package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.isArchive
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.entriesIn

/**
 * A core in RetroArch's core folder, what it calls itself, and what its info file says: the [systems] it plays,
 * and the [logName] that the folder of its play time logs has.
 */
internal data class InstalledCore(
    val name: String,
    val library: String,
    val systems: Set<String>,
    val logName: String = library,
    val label: String = library,
) {
    fun plays(platform: String?): Boolean = SYSTEMS[platform] in systems

    companion object {
        /** What the info files call each system, by sigil's name for it. */
        val SYSTEMS =
            mapOf(
                "gb" to "Nintendo - Game Boy",
                "gbc" to "Nintendo - Game Boy Color",
                "gba" to "Nintendo - Game Boy Advance",
                "n64" to "Nintendo - Nintendo 64",
                "nds" to "Nintendo - Nintendo DS",
                "genesis" to "Sega - Mega Drive - Genesis",
                "32x" to "Sega - 32X",
                "sms" to "Sega - Master System - Mark III",
                "gamegear" to "Sega - Game Gear",
                "segacd" to "Sega - Mega-CD - Sega CD",
                "psx" to "Sony - PlayStation",
                "psp" to "Sony - PlayStation Portable",
                "saturn" to "Sega - Saturn",
                "dreamcast" to "Sega - Dreamcast",
            )

        private val DISPLAY_NAME = Regex("""^display_name\s*=\s*"(.+)"\s*$""", RegexOption.MULTILINE)
        private val IN_BRACKETS = Regex("""\((.+)\)$""")
        private val DATABASE = Regex("""^database\s*=\s*"(.*)"\s*$""", RegexOption.MULTILINE)

        fun of(
            name: String,
            info: String,
        ): InstalledCore? {
            val library = RetroArchHistory.libraryName(name, info) ?: return null
            val systems =
                DATABASE
                    .find(info)
                    ?.groupValues
                    ?.get(1)
                    .orEmpty()
            val shown = DISPLAY_NAME.find(info)?.groupValues?.get(1)
            return InstalledCore(
                name,
                library,
                systems.split('|').toSet(),
                RetroArchHistory.infoName(info) ?: library,
                // `Nintendo - Nintendo 64 (ParaLLEl N64)`
                shown?.let { IN_BRACKETS.find(it)?.groupValues?.get(1) ?: it } ?: library,
            )
        }
    }
}

/** What the installed cores and a game's saves tell of the core that plays it. */
internal sealed interface CoreGuess {
    /** [inside] is the file in the game's archive that the saves are named after. */
    data class Known(
        val core: InstalledCore,
        val inside: String? = null,
    ) : CoreGuess

    /** Any of [cores] could, so only the player knows. */
    data class OneOf(
        val cores: List<InstalledCore>,
    ) : CoreGuess

    /** The game's saves aren't in the folder of an installed core. */
    data object OtherFolder : CoreGuess
}

/** Tells which core plays a game that RetroArch's history and playlists don't name. */
internal class InstalledCores(
    private val access: SaveRootAccess,
    private val config: RetroArchConfig,
    private val answers: CoreAnswers,
) {
    private var read: List<InstalledCore>? = null
    private var logs: List<FileEntry>? = null

    suspend fun all(): List<InstalledCore> =
        read ?: access
            .entriesIn(config.coresDir)
            .mapNotNull { RetroArchHistory.coreName(it.path) }
            .sorted()
            .mapNotNull { core ->
                access.readText("${config.infoDir}/${core}_libretro.info")?.let { InstalledCore.of(core, it) }
            }.also { read = it }

    /** The play time logs, newest first. RetroArch writes one when a game closes (runtime_file.c). */
    private suspend fun playLogs(): List<FileEntry> =
        logs ?: access
            .entriesIn(config.playLogDir, 2)
            .filter { !it.isDirectory && it.path.endsWith(LOG_SUFFIX) }
            .sortedByDescending { it.mtimeMs }
            .also { logs = it }

    /** The core of [able] in whose folder the newest play time log of [game] is. */
    private suspend fun lastPlayedIn(
        game: LocalGame,
        able: List<InstalledCore>,
    ): InstalledCore? {
        val name = "/${stemOf(game.path)}$LOG_SUFFIX"
        return playLogs().filter { "/${it.path}".endsWith(name) }.firstNotNullOfOrNull { log ->
            able.lastOrNull { "/${log.path}".endsWith("/${it.logName}$name") }
        }
    }

    /**
     * The core that made the newest of the [saved] files of [game], by the folder it is in. Without core
     * folders, the one a play time log names, the core of the player's [answers], or else the only installed one
     * that plays the system. Null when nothing tells, and asking wouldn't help. An answer for the whole system
     * doesn't count for a core whose save under the game's name [isShared] with another game.
     */
    suspend fun coreOf(
        game: LocalGame,
        saved: List<SavedFile>,
        isShared: (InstalledCore) -> Boolean = { false },
    ): CoreGuess? {
        val able = all().filter { it.plays(game.platform) }
        val folders = saved.mapNotNull { it.coreFolder }
        // RetroArch passes over a file outside the core folders when there is one in them.
        val folder = folders.firstOrNull { it.isNotEmpty() } ?: folders.firstOrNull()
        return when {
            // Builds of one core share a name, and the last is the newer one.
            folder != null ->
                able.lastOrNull { it.library == folder }?.let(CoreGuess::Known)
                    // An installed core that doesn't say it plays the system, or no list of cores, proves nothing.
                    ?: CoreGuess.OtherFolder.takeIf { all().isNotEmpty() && all().none { it.library == folder } }
            // The file inside names the saves, and only the history tells which one that is.
            saved.isEmpty() && isArchive(game.path) -> null
            else -> {
                val named = { name: String? -> able.firstOrNull { it.name == name } }
                val known =
                    lastPlayedIn(game, able)
                        ?: named(answers.byGame[game.path])
                        ?: named(answers.forSystemOf(game))?.takeUnless(isShared)
                        ?: able.singleOrNull()
                known?.let(CoreGuess::Known) ?: able.takeIf { it.isNotEmpty() }?.let(CoreGuess::OneOf)
            }
        }
    }

    private companion object {
        const val LOG_SUFFIX = ".lrtl"
    }
}

/**
 * The [games], and those that RetroArch [listed] with their cores, by the names their saves get. Two of one name
 * can share a save file, and then nothing tells whose it is.
 */
internal class Namesakes(
    games: List<LocalGame>,
    listed: Map<String, PlayedWith>,
    config: RetroArchConfig,
) {
    private val sorted = config.saves.byCore && config.states.byCore
    private val games = games.flatMap { game -> namesOf(game).map { it to game } }.groupBy({ it.first }, { it.second })
    private val listed = listed.entries.groupBy { stemOf(it.value.contentOf(it.key)) }

    /** [guess] without the cores whose save under the name of [game] could be of another game. */
    fun settle(
        game: LocalGame,
        guess: CoreGuess,
    ): CoreGuess? =
        when (guess) {
            is CoreGuess.Known -> guess.takeUnless { couldOwn(game, it.core) }
            is CoreGuess.OneOf ->
                guess.cores
                    .filterNot { couldOwn(game, it) }
                    .takeIf { it.isNotEmpty() }
                    ?.let(CoreGuess::OneOf)
            CoreGuess.OtherFolder -> guess
        }

    fun couldOwn(
        game: LocalGame,
        core: InstalledCore,
    ): Boolean =
        namesOf(game).any { name ->
            games[name].orEmpty().any { it.path != game.path && (!sorted || core.plays(it.platform)) } ||
                listed[name].orEmpty().any { it.key != game.path && (!sorted || it.value.core == core.name) }
        }
}

/** This guess for [game], whose newest file in [saved] tells whether the file in its archive names its saves. */
internal fun CoreGuess.namedAs(
    game: LocalGame,
    saved: List<SavedFile>,
): CoreGuess {
    val newest = saved.firstOrNull()?.name
    val inside = game.inside?.takeIf { stemOf(it) == newest && newest != stemOf(game.path) }
    return if (this is CoreGuess.Known) copy(inside = inside) else this
}

/** The cores of the games, by path, that have one. */
internal fun Map<String, CoreGuess>.known(): Map<String, PlayedWith> =
    entries
        .mapNotNull { (path, guess) ->
            (guess as? CoreGuess.Known)?.let { path to PlayedWith(it.core.name, it.inside) }
        }.toMap()

/** The cores to choose from for the games, by path, whose core only the player knows. */
internal fun Map<String, CoreGuess>.questions(): Map<String, List<CoreChoice>> =
    entries
        .mapNotNull { (path, guess) ->
            (guess as? CoreGuess.OneOf)?.let { path to it.cores.map { core -> CoreChoice(core.name, core.label) } }
        }.toMap()
