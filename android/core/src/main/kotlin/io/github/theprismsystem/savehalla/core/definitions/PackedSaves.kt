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
    /** What a unit calls each game, when another device can have another name for the same one. */
    val unitId: String? = null,
    /** The IDs on the discs of the only games with these [files], such as `GMSE01`. The files don't name them. */
    val games: List<String> = emptyList(),
) {
    /** The folders that have the saves of all games, without the save root itself. */
    val folders: List<String>
        get() = files.map { GamePath(it).fixed.trimEnd('/') }.filter { it.isNotEmpty() }.distinct()

    /** The files of every game. */
    val ofAny: PackedFiles by lazy { named(GamePart.entries.associateWith { "*" }) }

    fun isFor(game: GameIdentity): Boolean = games.isEmpty() || "${game.rawSerial}${game.maker.orEmpty()}" in games

    fun of(game: GameIdentity): PackedFiles {
        if (!isFor(game)) return PackedFiles(emptyList())
        val parts =
            partsOf(game.titleId) + mapOf(GamePart.SAVE_ID to game.saveId, GamePart.SERIAL to game.rawSerial)
        return named(if (lowerCase) parts.mapValues { it.value.lowercase() } else parts)
    }

    private fun named(parts: Map<GamePart, String>): PackedFiles {
        val inUnit = unitId?.let { id -> parts.mapValues { id } } ?: parts
        return PackedFiles(
            files.mapNotNull { file ->
                GamePath(file).of(parts)?.let { PackedPath(it, checkNotNull(GamePath(file).of(inUnit))) }
            },
        )
    }
}

/** The files of one game, or of all, by their [paths]. */
class PackedFiles internal constructor(
    private val paths: List<PackedPath>,
) {
    /** The files in [listing] that are the game's. */
    fun among(listing: List<String>): List<String> = listing.filter(::holds).sorted()

    fun holds(path: String): Boolean = nameOf(path) != null

    /** What a unit calls the file at [path], spelled as the layout has it. Null for another game's. */
    fun nameOf(path: String): String? = paths.firstNotNullOfOrNull { it.nameOf(path) }

    /** Where the file that a unit calls [name] goes. Null for one that isn't the game's. */
    fun pathOf(name: String): String? = paths.firstNotNullOfOrNull { it.pathOf(name) }

    /** The folders of [path] that the layout names, and so the same for all spellings of one file when lower-case. */
    fun folderOf(path: String): String = paths.first { it.nameOf(path) != null }.folderOf(path)
}

/** A path on the device, and the one in a unit. Both have the same `*` in them, and either ends in `/` or neither. */
internal class PackedPath(
    private val local: String,
    private val unit: String,
) {
    private val localForm = formOf(local)
    private val unitForm = formOf(unit)
    private val folders = local.count { it == '/' }

    fun nameOf(path: String): String? = localForm.moved(path, unit)

    fun pathOf(name: String): String? = unitForm.moved(name, local)

    fun folderOf(path: String): String = path.split('/').take(folders).joinToString("/")

    /** [path], which has this form, as [into] has it. */
    private fun Regex.moved(
        path: String,
        into: String,
    ): String? {
        val match = matchEntire(path)?.takeIf { path.split('/').none { it == ".." || it == "." } } ?: return null
        val open = match.groupValues.drop(1).iterator()
        val named = into.split('*').reduce { all, next -> all + open.next() + next }
        return if (into.endsWith("/")) named + open.next() else named
    }

    /** A group for each `*`, and one for all that is in a folder. */
    private fun formOf(path: String) =
        Regex(
            path.split('*').joinToString("([^/]*)") { Regex.escape(it) } + if (path.endsWith("/")) "(.*[^/])" else "",
            RegexOption.IGNORE_CASE,
        )
}
