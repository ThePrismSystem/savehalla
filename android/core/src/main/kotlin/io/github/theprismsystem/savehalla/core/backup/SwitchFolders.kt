package io.github.theprismsystem.savehalla.core.backup

/**
 * Save folders of the layout Peanuts, Asterwake and Banana Native share: `saves/<title id>`, which a
 * setting can move. That setting can name a folder other games save in too.
 */
internal object SwitchFolders {
    const val LAYOUT = "peanuts"
    private const val TITLE = "[0-9A-Fa-f]{16}"

    /** A game's folder with what stands beside it, such as `<title id>_device`. */
    private val GAME_FOLDER = Regex("^saves/($TITLE)[^/]*")

    /** A folder named by a game's ID. Other 16 digits, such as a profile's or a hash, name no game. */
    private val TITLE_FOLDER = Regex("(0[1-9A-Fa-f]00[0-9A-Fa-f]{12})(?![0-9A-Za-z]).*")

    /** Left out are extensions Switch games use too, such as sav and bin. */
    private val OTHER_SAVES = setOf("srm", "gci", "mcd", "mcr", "ps2", "dsv", "eep", "sra", "fla", "mpk", "bkr", "bcr")

    /** The part of [path] that tells whose save it is. A folder inside a game's own names no other game. */
    fun ownerPart(path: String): String = GAME_FOLDER.find(path)?.value ?: path

    /** Whether a file at [path] is in a folder of another game than [titleId]. */
    fun isOfAnother(
        path: String,
        titleId: String,
    ): Boolean =
        path.split('/').dropLast(1).any { name ->
            TITLE_FOLDER.matchEntire(name)?.let { !it.groupValues[1].equals(titleId, ignoreCase = true) } == true
        }

    /** Whether one of [paths], below the save root, is another game's save inside a game's own folder. */
    fun holdOthers(paths: Collection<String>): Boolean = paths.any { othersIn(it) != null }

    private fun idOf(path: String): String? = GAME_FOLDER.find(path)?.let { it.groupValues[1].uppercase() }

    /** Whether [path] is a save as RetroArch and the emulators of older systems name them, even one never synced. */
    private fun isOfOtherSystem(path: String) = path.substringAfterLast('.').lowercase() in OTHER_SAVES

    /** The ID, in capitals, of the game in whose folder [path] is another game's save. */
    private fun othersIn(path: String): String? =
        GAME_FOLDER.find(path)?.let { folder ->
            val id = folder.groupValues[1]
            id.uppercase().takeIf { isOfAnother(path.substring(folder.range.last + 1), id) }
        }

    /**
     * The real save folders, by game path, of the [targets] whose folder holds more than their own save:
     * another game's in [snapshot], another game's folder, or one of the folders and files [inUse] for
     * something else, such as another emulator's saves or the game files.
     */
    fun shared(
        targets: List<GameTarget>,
        snapshot: SaveSnapshot,
        redirects: Map<String, String>,
        root: String,
        inUse: Collection<String> = emptyList(),
    ): Map<String, String> {
        val holding =
            snapshot.entries.keys
                .mapNotNull { path -> othersIn(path) ?: idOf(path)?.takeIf { isOfOtherSystem(path) } }
                .toSet()
        val all = redirects["saves"] ?: "$root/saves"

        fun folderOf(id: String) =
            redirects.entries.firstOrNull { it.key.equals("saves/$id", ignoreCase = true) }?.value ?: "$all/$id"
        val folders =
            targets
                .mapNotNull { it.game.identity?.titleId }
                .map(String::uppercase)
                .distinct()
                .associateWith(::folderOf)
        return targets
            .mapNotNull { target ->
                val id = target.game.identity?.titleId ?: return@mapNotNull null
                val folder = folderOf(id)
                val others =
                    folders.filterKeys { !it.equals(id, ignoreCase = true) }.values +
                        redirects.filterKeys { !isFolderOf(it, id) }.values + inUse + all
                val isShared =
                    id.uppercase() in holding ||
                        isOfAnother("${folder.substringAfterLast('/')}/", id) ||
                        others.any { "$it/".startsWith("$folder/", ignoreCase = true) }
                (target.game.path to folder).takeIf { isShared }
            }.toMap()
    }

    private fun isFolderOf(
        key: String,
        titleId: String,
    ) = key.startsWith("saves/$titleId", ignoreCase = true)
}
