package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess

/** Where RetroArch keeps what it saves of the [game], which is named after the file at [content]. */
internal class Placed(
    val game: String,
    val content: String,
    val place: Placement,
)

/** A [core], the folders it saves in, and its options that change which files it saves to. */
internal data class Placement(
    val core: String,
    val saves: String,
    val states: String,
    val options: Map<String, String>,
    val loadsAutoState: Boolean = true,
) {
    /** Both folders sit below the group's root, so neither is the root itself. */
    fun group(
        definition: EmulatorDefinition,
        paths: Set<String>,
        contents: Map<String, String>,
        standIns: Set<String>,
    ): CoreGroup {
        val shared =
            saves
                .split('/')
                .zip(states.split('/'))
                .takeWhile { (a, b) -> a == b }
                .joinToString("/") { it.first }
        val root = if (shared == saves || shared == states) shared.substringBeforeLast('/') else shared
        val saveFolder = saves.removePrefix("$root/")
        val stateFolder = states.removePrefix("$root/")
        val rules =
            definition.states.map { it.copy(folder = stateFolder, auto = it.auto.takeIf { loadsAutoState }) }
        val core = definition.copy(layout = core, states = rules)
        val standsIn = standIns.any { states == it || states.startsWith("$it/") }
        return CoreGroup(core, root, saveFolder, paths, options, contents, standsIn)
    }
}

/** Finds where RetroArch saves each game. [parse] reads the config with a game's override files over it. */
internal class Placer(
    private val access: SaveRootAccess,
    private val config: RetroArchConfig,
    private val libraries: Libraries,
    private val parse: suspend (overrides: List<String>) -> RetroArchConfig,
) {
    private val files = CoreFiles(access, config)

    /** Null without the info file of the core, which has the name of its folders. */
    suspend fun place(
        game: String,
        played: PlayedWith,
    ): Placed? {
        val library = libraries.nameOf(played.core) ?: return null
        // A game opened from a zip is named after the file in it, in the zip's folder.
        val content = played.contentOf(game)
        val own = files.overrides(library, content)
        val used = if (own.isEmpty()) config else parse(own)
        return Placed(game, content, placement(played.core, library, content, used))
    }

    private suspend fun placement(
        core: String,
        library: String,
        content: String,
        used: RetroArchConfig,
    ): Placement {
        val options = files.options(library, content, used.coreOptions)
        val folder = used.saves.folderFor(content, library)
        val stem = "$folder/${stemOf(content)}"
        val older =
            CoreSaves.mayBeOlderSaturn(core, options) && access.exists("$stem.bkr") && !access.exists("$stem.srm")
        val saves =
            if (CoreSaves.inSystemFolder(core, options)) {
                "${used.systemDir ?: content.substringBeforeLast('/')}/$DREAMCAST"
            } else {
                folder
            }
        return Placement(
            core,
            saves,
            used.states.folderFor(content, library),
            if (older) options + CoreSaves.olderSaturn else options,
            used.loadsAutoState,
        )
    }

    private companion object {
        const val DREAMCAST = "dc"
    }
}

/** What each core calls itself, from the `.info` files in [dir], each read once. */
internal class Libraries(
    private val access: SaveRootAccess,
    private val dir: String,
) {
    private val names = HashMap<String, String?>()

    suspend fun nameOf(core: String): String? =
        names.getOrPut(core) {
            access.readText("$dir/${core}_libretro.info")?.let { RetroArchHistory.libraryName(core, it) }
        }
}

/** The file whose name RetroArch gives the saves of the game at [path]. */
internal fun PlayedWith.contentOf(path: String): String =
    inside?.let { "${path.substringBeforeLast('/')}/${it.substringAfterLast('/')}" } ?: path
