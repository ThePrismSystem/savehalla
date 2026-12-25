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

    /** The folders the emulators keep saves in, below a save root that can hold installed games as well. */
    private val SAVE_PLACE =
        Regex(
            """(^saves|us(e)?r/save|savedata|title/[0-9a-f]{8}/[0-9a-f]{8}/data|/00000001|Card [AB])/""",
            RegexOption.IGNORE_CASE,
        )

    /** Whether the file at [path] is where an emulator keeps saves. A memory card can be blank, so it doesn't count. */
    fun isSaveFile(path: String): Boolean = SAVE_PLACE.containsMatchIn(path) && !isCard(path)

    private fun isCard(path: String) =
        path.substringAfterLast('/').substringAfterLast('.', "").lowercase() in CARD_EXTENSIONS

    /** Paths per game path. [cardIds] gives the title IDs on a card, or nothing for a file that isn't one. */
    fun locate(
        targets: List<GameTarget>,
        snapshot: SaveSnapshot,
        cardIds: (String) -> List<String>,
    ): Map<String, List<String>> {
        val files = snapshot.files
        val cards =
            files
                .filter(::isCard)
                .associateWith(cardIds)
        return targets.associate { it.game.path to locateOne(it, files, cards) }
    }

    /**
     * What follows the game's name in the saves RetroArch's cores and melonDS keep: an extension, with a
     * card's number or a VMU's port before it. Anything longer is another game's name.
     */
    private val STEM_SAVE =
        Regex(
            """(\d+\.|[A-D][12]\.)?""" +
                "(srm|sav|rtc|brm|bkr|bcr|smpc|ram|mcr|mcd|ps2|bin|dsv|psr|eep|eeprom|sra|fla|flash|mpk|nv|ups|ips)",
            RegexOption.IGNORE_CASE,
        )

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
                        name.startsWith(prefix) && STEM_SAVE.matches(name.removePrefix(prefix)) && name !in game
                    }.sorted()
        }
    }

    /**
     * [target] with its saves named after the disc last played, for a set whose discs each have a save file
     * in [folder]; the first disc when none has.
     */
    fun byPlayedDisc(
        target: GameTarget,
        snapshot: SaveSnapshot,
        folder: String,
    ): GameTarget {
        if (target.otherDiscs.isEmpty()) return target
        val last =
            target.paths.map { target.copy(contentPath = it) }.maxByOrNull { disc ->
                locateByStem(listOf(disc), snapshot, folder)
                    .values
                    .flatten()
                    .maxOfOrNull { snapshot.entries.getValue(it).mtimeMs } ?: 0L
            }
        return last ?: target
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
        val ids =
            (listOf(target.game) + target.otherDiscs)
                .mapNotNull { it.identity }
                .flatMap { listOf(it.saveId, it.titleId) }
                .filter { it.length >= MIN_ID }
                .distinct()
        return files.filter { path ->
            ids.any { path.contains(it, ignoreCase = true) } ||
                cards[path].orEmpty().any { owner -> ids.any { owner.equals(it, ignoreCase = true) } }
        }
    }
}
