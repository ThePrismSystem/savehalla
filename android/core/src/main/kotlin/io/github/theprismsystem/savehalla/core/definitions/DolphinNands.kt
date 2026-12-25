package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.files.Walked

/**
 * Wii folders of games' own: `[Main.General] NANDRootPath` in a game's Dolphin settings replaces the Wii
 * folder while that game runs (UICommon.cpp InitCustomPaths, called on each change of settings).
 */
object DolphinNands {
    private const val TITLES = "title"
    private const val DISCS = "00010000"
    private const val ID = 4
    private const val HEX = 16

    /**
     * The start of a game's ID to the Wii folder its settings file names, from the files' [texts]. Shorter
     * names come first, as Dolphin reads them.
     */
    fun named(texts: Map<String, String>): Map<String, String> =
        texts
            .mapNotNull { (file, text) ->
                IniFile
                    .parse(text)["Main.General"]
                    ?.get("NANDRootPath")
                    ?.trimEnd('/')
                    ?.takeIf { it.startsWith("/") }
                    ?.let { file.removeSuffix(".ini").take(ID) to it }
            }.sortedBy { it.first.length }
            .toMap()

    /**
     * Where the saves of the games whose IDs start with [id] really are, by their folder below the save root.
     * [walked] lists the title folder in [nand], two levels deep.
     */
    fun redirects(
        id: String,
        nand: String,
        walked: Walked?,
    ): Map<String, String> {
        val there =
            walked
                ?.entries
                .orEmpty()
                .filter { it.isDirectory && '/' in it.path && idOf(it.path.substringAfter('/')).startsWith(id) }
                .map { it.path }
        // A disc's folder isn't there before its first save.
        val own = if (id.length == ID) listOf("$DISCS/${hexOf(id)}") else emptyList()
        return (there + own).distinct().associate { "Wii/$TITLES/$it" to "$nand/$TITLES/$it" }
    }

    fun titlesIn(nand: String): String = "$nand/$TITLES"

    private fun hexOf(id: String) = id.map { "%02x".format(it.code) }.joinToString("")

    private fun idOf(hex: String): String = hex.chunked(2).mapNotNull { it.toIntOrNull(HEX)?.toChar() }.joinToString("")
}
