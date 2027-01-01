package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlinx.serialization.Serializable

/**
 * Saves of a layout that sigil doesn't know, which SaveHalla packs itself. [files] are the paths below the save root
 * of one game's files, as [GamePath]s. One that ends in `/` is a folder with all that's in it, and `*` stands for any
 * part of a name. Names are matched without case.
 */
@Serializable
data class PackedSaves(
    val files: List<String>,
    /** IDs in file names are in lower case, whatever case sigil gives them in. */
    val lowerCase: Boolean = false,
) {
    /** The folders that have the saves of all games, without the save root itself. */
    val folders: List<String> get() = files.map { GamePath(it).fixed }.filter { it.isNotEmpty() }.distinct()

    /** The files of every game. */
    val ofAny: PackedFiles by lazy { named(GamePart.entries.associateWith { "*" }) }

    fun of(game: GameIdentity): PackedFiles {
        val parts =
            partsOf(game.titleId) + mapOf(GamePart.SAVE_ID to game.saveId, GamePart.SERIAL to game.rawSerial)
        return named(if (lowerCase) parts.mapValues { it.value.lowercase() } else parts)
    }

    private fun named(parts: Map<GamePart, String>) =
        PackedFiles(files.mapNotNull { GamePath(it).of(parts) }.map(::PackedPath))
}

/** The files of one game, or of all, by their [paths]. */
class PackedFiles internal constructor(
    private val paths: List<PackedPath>,
) {
    /** The files in [listing] that are the game's. */
    fun among(listing: List<String>): List<String> = listing.filter(::holds).sorted()

    fun holds(path: String): Boolean = nameOf(path) != null

    /** What a unit calls the file at [path], its folders spelled as the layout has them. Null for another game's. */
    fun nameOf(path: String): String? = paths.firstNotNullOfOrNull { it.nameOf(path) }

    /** The folders of [path] that the layout names, and so the same for all spellings of one file when lower-case. */
    fun folderOf(path: String): String = paths.first { it.nameOf(path) != null }.folderOf(path)
}

internal class PackedPath(
    path: String,
) {
    private val isFolder = path.endsWith("/")
    private val names = path.trimEnd('/').split('/')
    private val folders = if (isFolder) names.size else names.size - 1
    private val form =
        Regex(
            names.joinToString("/") { name -> name.split('*').joinToString("[^/]*") { Regex.escape(it) } } +
                if (isFolder) "/.*[^/]" else "",
            RegexOption.IGNORE_CASE,
        )

    fun nameOf(path: String): String? {
        val parts = path.split('/')
        if (!form.matches(path) || parts.any { it == ".." || it == "." }) return null
        return (names.zip(parts) { ours, theirs -> if ('*' in ours) theirs else ours } + parts.drop(names.size))
            .joinToString("/")
    }

    fun folderOf(path: String): String = path.split('/').take(folders).joinToString("/")
}
