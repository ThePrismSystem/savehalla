package io.github.theprismsystem.savehalla.core.melonds

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.PrefsXml
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.retroarch.CorePlan
import io.github.theprismsystem.savehalla.core.sync.DocumentTree

/**
 * Places each game's saves as melonDS Android does (SramProvider, getSaveFileDirectory). They are
 * `<game>.sav` or `<game>.srm` beside the game, unless a save folder is chosen. States are beside
 * the saves when they share a folder. melonDS doesn't know the folder of a game a frontend opened
 * from outside its library, so that game's saves are in the app's own folder.
 */
object MelonPlanner {
    private const val SRM_LAYOUT = "libretro"
    private const val SAVE_DIR = "save_dir"
    private const val ROM_DIR = "rom_dir"

    /** The games grouped by save folder. Throws when the chosen folder is one SaveHalla can't reach. */
    fun plan(
        definition: EmulatorDefinition,
        pkg: String,
        settings: String?,
        games: List<LocalGame>,
    ): CorePlan.Groups {
        val keys = checkNotNull(definition.melonSaves)
        val prefs = PrefsXml(settings)
        val chosen = prefs.text(keys.folderKey)?.takeUnless { prefs.flag(keys.besideGameKey, true) }
        val shared = chosen?.let { DocumentTree.settingPath(it)?.trimEnd('/') }
        val library = prefs.texts(keys.searchDirsKey).map { DocumentTree.toPath(it)?.trimEnd('/') }
        val elsewhere = PathTemplate.resolve(keys.elsewhere, pkg)
        val layout = if (prefs.flag(keys.srmKey, false)) SRM_LAYOUT else definition.layout
        val location = (prefs.text(keys.stateLocationKey) ?: SAVE_DIR).lowercase()
        val statesWithSaves = location == SAVE_DIR || (location == ROM_DIR && chosen == null)
        val groups =
            if (chosen != null && shared == null) {
                emptyList()
            } else {
                games
                    .groupBy({ shared ?: folderOf(it.path, library) ?: elsewhere }, { it.path })
                    .map { (folder, paths) ->
                        val name = folder.substringAfterLast('/')
                        val states =
                            if (statesWithSaves) {
                                definition.states.map {
                                    it.copy(
                                        folder = name,
                                    )
                                }
                            } else {
                                emptyList()
                            }
                        CoreGroup(
                            definition.copy(layout = layout, states = states),
                            folder.substringBeforeLast('/'),
                            name,
                            paths.toSet(),
                        )
                    }
            }
        return CorePlan.Groups(groups, emptySet())
    }

    /** The game's own folder when the [library] covers it, or may: a folder there SaveHalla can't place is null. */
    private fun folderOf(
        game: String,
        library: List<String?>,
    ): String? =
        game.substringBeforeLast('/').takeIf { library.any { folder -> folder == null || game.startsWith("$folder/") } }
}
