package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import io.github.theprismsystem.savehalla.core.sync.Redirects
import kotlinx.serialization.Serializable
import org.w3c.dom.Element

/**
 * Where the player moved saves out of the save root. [global] and [perGame] are for layouts that keep
 * them in `saves/<title id>` with the device save in `saves/<title id>_device`, as the peanuts layout
 * does: [global] names one folder that holds a `<title id>` folder per game, and [perGame] names a
 * game's own folder, used as it is. [moves] are other folders below the root that a setting can move.
 * [secondaryRoots] are second roots a setting names for a folder.
 */
@Serializable
data class SaveFolders(
    val global: SaveRootSource? = null,
    val perGame: PerGameFolders? = null,
    val moves: List<MovedFolder> = emptyList(),
    val secondaryRoots: List<SecondaryRoot> = emptyList(),
) {
    /**
     * Where each of [moves] went, by its folder below the save [root]. [read] gives a settings file's text by
     * its [PathTemplate]. A move whose folder is relative to another folder sees that folder's own move.
     */
    suspend fun moved(
        root: String,
        read: suspend (String) -> String?,
    ): Map<String, String> {
        val resolved = linkedMapOf<String, String>()
        for (move in moves) {
            val base = move.relativeTo?.let { resolved[it] ?: if (it.isEmpty()) root else "$root/$it" }
            move.from
                .firstNotNullOfOrNull { source -> read(source.file)?.let { source.rootFrom(it, base) } }
                ?.let { resolved[move.folder] = it.trimEnd('/') }
        }
        return resolved
    }

    companion object {
        private const val SAVES = "saves"
        private const val DEVICE = "_device"

        /** A game's own folder wins, unless it is the global folder itself. */
        fun redirects(
            global: String?,
            perGame: Map<String, String>,
        ): Redirects {
            val shared = global?.trimEnd('/')
            val own =
                perGame
                    .filterValues { it.trimEnd('/') != shared }
                    .flatMap { (id, folder) ->
                        val path = folder.trimEnd('/')
                        listOf("$SAVES/$id" to path, "$SAVES/$id$DEVICE" to "$path$DEVICE")
                    }
            return Redirects(listOfNotNull(shared?.let { SAVES to it }).toMap() + own)
        }
    }
}

/**
 * A second root for [folder], named by the first of [from] that names one. Each folder [depth] levels below
 * it that [folder] doesn't have is read from the second root, as XenDroid does with its content root.
 */
@Serializable
data class SecondaryRoot(
    val folder: String,
    val from: List<SaveRootSource>,
    val depth: Int,
)

/**
 * A [folder] below the save root that a setting can move elsewhere: the first of [from] that names a folder
 * wins. With [relativeTo], a relative value is below that folder of the save root, `""` being the root itself.
 */
@Serializable
data class MovedFolder(
    val folder: String,
    val from: List<SaveRootSource>,
    val relativeTo: String? = null,
)

/**
 * A prefs-xml file ([file] is a [PathTemplate]) whose strings named `<keyPrefix><title id>` each name
 * a game's folder.
 */
@Serializable
data class PerGameFolders(
    val file: String,
    val keyPrefix: String,
) {
    /** Title ID to folder, from the file's [text]. */
    fun read(text: String): Map<String, String> {
        val nodes = (XmlText.parse(text) ?: return emptyMap()).documentElement.childNodes
        return (0 until nodes.length)
            .map(nodes::item)
            .filterIsInstance<Element>()
            .filter { it.tagName == "string" && it.getAttribute("name").startsWith(keyPrefix) }
            .mapNotNull { element ->
                val folder = DocumentTree.toPath(element.textContent.trim())?.trimEnd('/')
                folder?.takeIf { it.isNotEmpty() }?.let { element.getAttribute("name").removePrefix(keyPrefix) to it }
            }.toMap()
    }
}
