package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.upload.DiscFiles
import java.io.File

/**
 * Which files in a save root are each game's, so only games whose files changed are collected.
 * Sigil decides what goes in the upload; this only decides when to ask it. A file is a game's when
 * its path holds the game's save ID or title ID (a GameCube GCI name, a Switch, 3DS or PSP save
 * folder), and a memory card is the game's when the card holds a save with the game's title ID.
 */
object SaveLocator {
    private const val MIN_ID = 4
    private val CARD_EXTENSIONS = setOf("mcd", "mcr", "gme", "vmp", "ps2", "raw")

    /** Paths per game path. [cardIds] gives the title IDs on a card, or nothing for a file that isn't one. */
    fun locate(
        targets: List<GameTarget>,
        snapshot: SaveSnapshot,
        cardIds: (String) -> List<String>,
    ): Map<String, List<String>> {
        val files =
            snapshot.entries
                .filterValues { !it.isDirectory }
                .keys
                .sorted()
        val cards =
            files
                .filter {
                    it.substringAfterLast('/').substringAfterLast('.', "").lowercase() in CARD_EXTENSIONS
                }.associateWith(cardIds)
        return targets.associate { it.game.path to locateOne(it, files, cards) }
    }

    /**
     * Saves named after the game's file, as RetroArch keeps them, directly in [folder]. When that's
     * the game's own folder, the game file and a disc sheet's tracks aren't saves.
     */
    fun locateByStem(
        targets: List<GameTarget>,
        snapshot: SaveSnapshot,
        folder: String,
    ): Map<String, List<String>> {
        val files =
            snapshot.entries.filterValues { !it.isDirectory }.keys.filter {
                it.substringBeforeLast('/') ==
                    folder
            }
        return targets.associate { target ->
            val prefix = "${stemOf(target.contentPath)}."
            val game = gameFileNames(target.contentPath)
            target.game.path to
                files
                    .filter {
                        val name = it.substringAfterLast('/')
                        name.startsWith(prefix) && name !in game
                    }.sorted()
        }
    }

    private fun gameFileNames(contentPath: String): Set<String> {
        val file = File(contentPath)
        return (DiscFiles.of(file).orEmpty().map { it.name } + file.name).toSet()
    }

    private fun locateOne(
        target: GameTarget,
        files: List<String>,
        cards: Map<String, List<String>>,
    ): List<String> {
        val identity = target.game.identity ?: return emptyList()
        val ids = listOf(identity.saveId, identity.titleId).filter { it.length >= MIN_ID }.distinct()
        return files.filter { path ->
            ids.any { path.contains(it, ignoreCase = true) } ||
                cards[path].orEmpty().any { owner -> ids.any { owner.equals(it, ignoreCase = true) } }
        }
    }
}
