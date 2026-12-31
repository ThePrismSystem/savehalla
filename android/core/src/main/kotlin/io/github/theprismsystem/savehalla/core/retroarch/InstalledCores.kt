package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.isArchive
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess

/** A core in RetroArch's core folder, what it calls itself, and the [systems] its info file says it plays. */
internal data class InstalledCore(
    val name: String,
    val library: String,
    val systems: Set<String>,
) {
    companion object {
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
            return InstalledCore(name, library, systems.split('|').toSet())
        }
    }
}

/** Tells which core plays a game that RetroArch's history and playlists don't name. */
internal class InstalledCores(
    private val access: SaveRootAccess,
    private val config: RetroArchConfig,
) {
    private var read: List<InstalledCore>? = null

    private suspend fun all(): List<InstalledCore> =
        read ?: access
            .walk(config.coresDir, 1)
            ?.entries
            .orEmpty()
            .mapNotNull { RetroArchHistory.coreName(it.path) }
            .sorted()
            .mapNotNull { core ->
                access.readText("${config.infoDir}/${core}_libretro.info")?.let { InstalledCore.of(core, it) }
            }.also { read = it }

    /**
     * The core that made the newest of the [saved] files of [game], by the folder it is in. Where no folder
     * names one, the only installed core that plays the system. Null when that doesn't settle it.
     */
    suspend fun coreOf(
        game: LocalGame,
        saved: List<SavedFile>,
    ): String? {
        val system = SYSTEMS[game.platform] ?: return null
        val able = all().filter { system in it.systems }
        val folders = saved.mapNotNull { it.coreFolder }
        return when {
            // Builds of one core share a name, and the last is the newer one.
            folders.isNotEmpty() -> folders.firstNotNullOfOrNull { name -> able.lastOrNull { it.library == name } }
            // The file inside names the saves, and only the history tells which one that is.
            saved.isEmpty() && isArchive(game.path) -> null
            else -> able.singleOrNull()
        }?.name
    }

    private companion object {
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
    }
}
