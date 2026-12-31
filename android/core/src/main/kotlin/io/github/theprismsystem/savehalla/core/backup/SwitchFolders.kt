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
    private val TITLE_FOLDER = Regex("($TITLE)(?![0-9A-Za-z]).*")

    /** The part of [path] that tells whose save it is. A folder inside a game's own names no other game. */
    fun ownerPart(path: String): String = GAME_FOLDER.find(path)?.value ?: path

    /** Whether a file at [path] is in a folder of another game than [titleId]. */
    fun isOfAnother(
        path: String,
        titleId: String,
    ): Boolean =
        path.split('/').any { name ->
            TITLE_FOLDER.matchEntire(name)?.let { !it.groupValues[1].equals(titleId, ignoreCase = true) } == true
        }

    /**
     * The real save folders, by game path, of the [targets] whose folder holds other games' saves too: one
     * in [snapshot], or a folder [redirects] gives another game.
     */
    fun shared(
        targets: List<GameTarget>,
        snapshot: SaveSnapshot,
        redirects: Map<String, String>,
        root: String,
    ): Map<String, String> {
        val holding =
            snapshot.entries.keys
                .mapNotNull { path ->
                    GAME_FOLDER.find(path)?.let { folder ->
                        val id = folder.groupValues[1]
                        id.uppercase().takeIf { isOfAnother(path.substring(folder.range.last + 1), id) }
                    }
                }.toSet()
        return targets
            .mapNotNull { target ->
                val id = target.game.identity?.titleId ?: return@mapNotNull null
                val own = redirects.entries.firstOrNull { it.key.equals("saves/$id", ignoreCase = true) }?.value
                val names =
                    own != null &&
                        redirects.any { (key, folder) -> !isFolderOf(key, id) && "$folder/".startsWith("$own/") }
                val folder = own ?: "${redirects["saves"] ?: "$root/saves"}/$id"
                (target.game.path to folder).takeIf { names || id.uppercase() in holding }
            }.toMap()
    }

    private fun isFolderOf(
        key: String,
        titleId: String,
    ) = key.startsWith("saves/$titleId", ignoreCase = true)
}
