package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.library.readOrNull
import io.github.theprismsystem.savehalla.core.library.referencedBy
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import java.io.File

/** Finds the games that RetroArch lists and the library doesn't have, by what their saves are called. */
internal class OtherGames(
    private val access: SaveRootAccess,
) {
    /**
     * Those of [listed] named as one of [placed]. An old entry has no file. RetroArch also lists the files that a disc
     * image is made of, and those are of the same game.
     */
    suspend fun namedAs(
        placed: List<Placed>,
        listed: Map<String, PlayedWith>,
    ): List<Map.Entry<String, PlayedWith>> {
        val known = placed.map { DocumentTree.real(it.game) }.toSet()
        val byName = placed.groupBy { stemOf(it.content).lowercase() }
        return listed.entries.filter { (path, played) ->
            val games = byName[stemOf(played.contentOf(path)).lowercase()].orEmpty()
            games.isNotEmpty() &&
                DocumentTree.real(path) !in known &&
                path.startsWith("/") &&
                games.none { areOneDisc(it.game, path) } &&
                access.exists(path)
        }
    }

    /** Whether one of the two files names the other, or both are parts of one image. */
    private fun areOneDisc(
        game: String,
        path: String,
    ): Boolean {
        val (one, other) = listOf(game, path).map { File(DocumentTree.real(it)) }
        val besides = one.parentFile == other.parentFile
        return (besides && listOf(one, other).all { it.extension.lowercase() in IMAGE }) ||
            names(one, other, besides) ||
            names(other, one, besides)
    }

    /**
     * A sheet that can't be read doesn't tell that the file [beside] it is of another game. Android's storage doesn't
     * tell letter case apart.
     */
    private fun names(
        sheet: File,
        file: File,
        beside: Boolean,
    ): Boolean =
        sheet.extension.lowercase() in SHEETS &&
            (readOrNull { referencedBy(sheet).any { it.equals(file.canonicalPath, ignoreCase = true) } } ?: beside)

    private companion object {
        val SHEETS = setOf("cue", "gdi", "m3u")

        /** The files that CloneCD and Alcohol make of one disc. */
        val IMAGE = setOf("ccd", "img", "sub", "mds", "mdf")
    }
}
