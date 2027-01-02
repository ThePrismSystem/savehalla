package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.romm.CatalogRom

/** The regions in the names of games, as No-Intro, Redump and GoodTools write them, lower-cased. */
object Regions {
    private val BRACKETED = Regex("""\(([^)]*)\)""")
    private val SEVERAL = Regex("[JUE]{2,3}")

    /** The regions one tag or name can mean. */
    private val NAMES: Map<String, Set<String>> =
        listOf(
            "usa",
            "europe",
            "japan",
            "world",
            "korea",
            "asia",
            "australia",
            "brazil",
            "canada",
            "china",
            "finland",
            "france",
            "germany",
            "greece",
            "hong kong",
            "italy",
            "netherlands",
            "norway",
            "russia",
            "spain",
            "sweden",
            "taiwan",
            "uk",
        ).associateWith(::setOf) + mapOf("england" to setOf("uk"), "holland" to setOf("netherlands"))

    /** Short tags. They count in capitals only, as `(No)` and `(Nl)` are languages. */
    private val CODES: Map<String, Set<String>> =
        mapOf(
            "A" to setOf("australia"),
            "AS" to setOf("asia"),
            "B" to setOf("brazil"),
            // RomM reads it as Canada, and GoodTools writes it for China.
            "C" to setOf("canada", "china"),
            "CH" to setOf("china"),
            "E" to setOf("europe"),
            "EU" to setOf("europe"),
            "F" to setOf("france"),
            "FN" to setOf("finland"),
            "G" to setOf("germany"),
            "GR" to setOf("greece"),
            "H" to setOf("netherlands"),
            "HK" to setOf("hong kong"),
            "I" to setOf("italy"),
            "J" to setOf("japan"),
            "JP" to setOf("japan"),
            "K" to setOf("korea"),
            "NL" to setOf("netherlands"),
            "NO" to setOf("norway"),
            "R" to setOf("russia"),
            "S" to setOf("spain"),
            "SW" to setOf("sweden"),
            "T" to setOf("taiwan"),
            "U" to setOf("usa"),
            "UK" to setOf("uk"),
            "US" to setOf("usa"),
            "W" to setOf("world"),
        )

    /** What RomM lists as regions that are none. */
    private val NONE = setOf("public domain", "unknown", "unlicensed")

    /** The regions named in round brackets, such as `(USA, Europe)` or `(JU)`. */
    fun inName(name: String): Set<String> =
        BRACKETED
            .findAll(name)
            .flatMap { it.groupValues[1].split(',') }
            .flatMap { tagged(it.trim()) }
            .toSet()

    private fun tagged(tag: String): Set<String> =
        NAMES[tag.lowercase()]
            ?: CODES[tag]
            ?: if (SEVERAL.matches(tag)) tag.flatMap { CODES.getValue(it.toString()) }.toSet() else emptySet()

    /** The regions RomM lists for a game. */
    fun ofRomm(regions: List<String>): Set<String> =
        regions
            .map { it.trim().lowercase() }
            .filterNot { it in NONE }
            .flatMap { NAMES[it] ?: setOf(it) }
            .toSet()

    /** Whether games of the regions [one] and [other] can be the same. One without a region can be any. */
    fun canBeSame(
        one: Set<String>,
        other: Set<String>,
    ): Boolean = one.isEmpty() || other.isEmpty() || "world" in one + other || one.any { it in other }
}

/**
 * Whether only one of this file and [rom], found by its ID or name, is a hack, a beta, a demo or a prototype. They can
 * still be one game, but their saves needn't fit each other.
 */
fun GameTarget.isOtherVariantThan(rom: CatalogRom): Boolean =
    matchedBy in setOf(MatchedBy.ID, MatchedBy.TITLE) &&
        Variant.inName(game.path.substringAfterLast('/')) != Variant.inName(rom.fsName)

/** What a file's name says it is other than the finished game: a hack of it, a beta, a demo or a prototype. */
enum class Variant {
    HACK,
    BETA,
    DEMO,
    PROTO,
    ;

    companion object {
        private val TAG = Regex("""[(\[]([^)\]]*)[)\]]""")
        private val WORDS =
            listOf(
                // GoodTools numbers them, such as [h1] or [h2C].
                HACK to Regex("""(?:hack|h\d)\b.*|h\d+\w?""", RegexOption.IGNORE_CASE),
                BETA to Regex("""beta\b.*""", RegexOption.IGNORE_CASE),
                DEMO to Regex("""(?:demo|sample)\b.*""", RegexOption.IGNORE_CASE),
                PROTO to Regex("""proto(?:type)?\b.*""", RegexOption.IGNORE_CASE),
            )

        /** Those in the tags of [name]. */
        fun inName(name: String): Set<Variant> =
            TAG
                .findAll(name)
                .mapNotNull { tag -> WORDS.firstOrNull { it.second.matches(tag.groupValues[1].trim()) }?.first }
                .toSet()
    }
}
