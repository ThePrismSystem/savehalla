package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.missingCard
import io.github.theprismsystem.savehalla.core.sync.reaches

/** The folders the settings name for saves and states, each looked at once. */
internal class SetFolders(
    private val access: SaveRootAccess,
    private val pkg: String,
) {
    private val usable = HashMap<String, Boolean>()
    private var granted: FolderGrants? = null
    private var asked = false

    /** The folders RetroArch can't use, by the one it uses instead of each. */
    val notes = LinkedHashMap<String, String>()

    /** The folders RetroArch uses instead of the ones it can't. */
    val standIns: Set<String> get() = notes.values.toSet()

    /** Notes which folders [config], read from [texts], has in place of those RetroArch can't use. */
    suspend fun note(
        texts: List<String>,
        config: RetroArchConfig,
    ) = texts.map(RetroArchConfig::values).forEach { set ->
        RetroArchConfig.SAVED_TO.zip(listOf(config.saves, config.states)).forEach { (key, used) ->
            val value = set[key]?.takeUnless { isUsable(it) } ?: return@forEach
            notes.getOrPut(DocumentTree.toPath(value) ?: value) { used.folder ?: BESIDE_THE_GAME }
        }
    }

    /** The SD cards the games' folders are on that aren't in. */
    val missingCards = LinkedHashSet<String>()

    /**
     * Whether [folder] is on an SD card that isn't in. What it holds is there again once the card is, and
     * what another folder has may be old.
     */
    suspend fun isOnMissingCard(folder: String): Boolean =
        access.missingCard(folder)?.also { missingCards += it } != null

    private suspend fun grants(): FolderGrants? {
        if (!asked) granted = access.grants(pkg)
        asked = true
        return granted
    }

    /** The values RetroArch ignores: it can't see a folder there (configuration.c, config_load_file). */
    suspend fun unusableIn(texts: List<String>): Set<String> =
        texts
            .flatMap { RetroArchConfig.values(it).entries }
            .filter { (key, value) -> key in RetroArchConfig.SAVED_TO && !isUsable(value) }
            .map { it.value }
            .toSet()

    private suspend fun isUsable(value: String): Boolean =
        usable.getOrPut(value) {
            val path = DocumentTree.toPath(value)
            when {
                // The content's folder, the default one and those below the config's own aren't chosen folders.
                value.isEmpty() || value == "default" || value.startsWith(":") || path == null -> true
                access.missingCard(path) != null -> true
                grants()?.reaches(value) == false -> false
                else -> access.exists(path)
            }
        }
}

private const val BESIDE_THE_GAME = "the game's folder"
