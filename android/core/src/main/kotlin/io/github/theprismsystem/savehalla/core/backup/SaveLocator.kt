package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
import io.github.theprismsystem.savehalla.core.library.readOrNull
import io.github.theprismsystem.savehalla.core.upload.DiscFiles
import java.io.File

/**
 * Which files in a save root are each game's, so only games whose files changed are collected.
 * Sigil decides what goes in the upload. This only decides when to ask it.
 *
 * A file is a game's when its path holds the game's save ID or title ID. Examples are a GameCube
 * GCI name, and a Switch, 3DS or PSP save folder. A memory card is the game's when the card holds a
 * save with the game's title ID.
 */
object SaveLocator {
    private val CARD_EXTENSIONS = setOf("mcd", "mcr", "gme", "vmp", "ps2", "raw")

    /** The folders the emulators keep saves in, below a save root that can hold installed games as well. */
    private val SAVE_PLACE =
        Regex(
            """(^saves|us(e)?r/save|savedata|title/[0-9a-f]{8}/[0-9a-f]{8}/data|/00000001|Card [AB])/""",
            RegexOption.IGNORE_CASE,
        )

    /** Whether the file at [path] is where an emulator keeps saves. A memory card can be blank, so it doesn't count. */
    fun isSaveFile(path: String): Boolean = SAVE_PLACE.containsMatchIn(path) && !isCard(path)

    internal fun isCard(path: String) =
        path == XboxDriveImage.FILE ||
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

    /** The extensions of the files that keep only a console's clock, as Game Boy and Saturn cores make them. */
    private const val CLOCKS = "rtc|smpc"

    /** A file with a console's clock. A game that was only opened has one too, so it is no save. */
    internal val CLOCK_FILE = Regex(""".*\.($CLOCKS)""", RegexOption.IGNORE_CASE)

    /**
     * What follows the game's name in the saves RetroArch's cores and melonDS keep: an extension, with a
     * card's number or a VMU's port before it. Anything longer is another game's name.
     */
    internal val STEM_SAVE =
        Regex(
            """(\d+\.|[A-D][12]\.)?""" +
                "(srm|sav|$CLOCKS|brm|bkr|bcr|ram|mcr|mcd|ps2|bin|dsv|psr|eep|eeprom|sra|fla|flash|mpk|nv|ups|ips)",
            RegexOption.IGNORE_CASE,
        )

    /**
     * Files every game of a platform shares, below the folder a RetroArch core saves in. Sigil reads no IDs on
     * them, so each game's collect finds out whether it has a save there.
     */
    internal val SHARED_VOLUMES =
        mapOf(
            "segacd" to Regex("""scd_[EUJ]\.brm|\d+[KM]bit_cart\.brm"""),
            "dreamcast" to Regex("""vmu_save_[A-D][12]\.bin"""),
            "saturn" to Regex("""mednafen_saturn_libretro_shared\.(bkr|bcr|smpc)|yabasanshiro/backup\.bin"""),
        )

    /** Whether the file at [path], relative to the save root, is one of [SHARED_VOLUMES]. */
    fun isSharedVolume(path: String): Boolean =
        SHARED_VOLUMES.values.any { volume ->
            generateSequence(path) { it.substringAfter('/', "").ifEmpty { null } }.any(volume::matches)
        }

    /** Cards every game shares, whose saves name their game. */
    internal val SHARED_CARD =
        Regex("""pcsx-card[12]\.mcd|duckstation_shared_card_[12]\.mcd|mednafen_psx_libretro_shared\.\d+\.mcr""")

    /** Cards and VMUs of one game's own, named after its ID in place of its file. */
    internal val ID_CARD = Regex("""(.+?)(_[12]\.mcd|\.[A-D][12]\.bin)""", RegexOption.IGNORE_CASE)

    /** Kronos keeps its files, named after the game's, in a folder of its own. */
    private val KRONOS = Regex("""kronos/saturn/(.+?)(-ext\d+[KM])?\.ram""")

    /**
     * The saves RetroArch's cores keep in [folder]: named after the game's file or its ID, or shared by every
     * game of its platform. When that's the game's own folder, the game file and a disc sheet's tracks aren't
     * saves. [cardIds] gives the title IDs on a card.
     */
    fun locateByStem(
        targets: List<GameTarget>,
        snapshot: SaveSnapshot,
        folder: String,
        cardIds: (String) -> List<String> = { emptyList() },
    ): Map<String, List<String>> {
        val files = snapshot.files.filter { it.startsWith("$folder/") }.map { it.removePrefix("$folder/") }
        val cards = files.filter(SHARED_CARD::matches).associateWith { cardIds("$folder/$it") }
        return targets.associate { target ->
            val game = gameFileNames(target.contentPath)
            target.game.path to
                files
                    .filter { it !in game && (isNamedAfter(target, it) || isSharedWith(target, it, cards[it])) }
                    .map { "$folder/$it" }
                    .sorted()
        }
    }

    private fun isNamedAfter(
        target: GameTarget,
        file: String,
    ): Boolean {
        val stem = stemOf(target.contentPath)
        val ids = idsOf(target)
        val id = ID_CARD.matchEntire(file)?.groupValues?.get(1)
        return when {
            file.startsWith(PSP_SAVES) -> ids.any { file.removePrefix(PSP_SAVES).startsWith(it, ignoreCase = true) }
            '/' in file -> KRONOS.matchEntire(file)?.groupValues?.get(1) == stem
            file.startsWith("$stem.") && STEM_SAVE.matches(file.removePrefix("$stem.")) -> true
            else -> id != null && ids.any { it.replace(NOT_IN_NAMES, "_").equals(id, ignoreCase = true) }
        }
    }

    internal const val PSP_SAVES = "PSP/SAVEDATA/"

    /** What Flycast replaces in a game's ID to name its VMU. */
    internal val NOT_IN_NAMES = Regex("""[ /\\:*?|<>]""")

    private fun isSharedWith(
        target: GameTarget,
        file: String,
        owners: List<String>?,
    ): Boolean =
        SHARED_VOLUMES[target.game.platform]?.matches(file) == true ||
            target.owns(owners.orEmpty())

    /**
     * [target] with its saves named after the disc last played, for a set whose discs each have a
     * save file in [folder]. The first disc when none has.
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
        return (readOrNull { DiscFiles.of(file) }.orEmpty().map { it.name } + file.name).toSet()
    }

    private fun locateOne(
        target: GameTarget,
        files: List<String>,
        cards: Map<String, List<String>>,
    ): List<String> =
        files.filter { path ->
            isNamedFor(target, path) ||
                FlycastCards.isOf(target, path) ||
                target.owns(cards[path].orEmpty())
        }
}
