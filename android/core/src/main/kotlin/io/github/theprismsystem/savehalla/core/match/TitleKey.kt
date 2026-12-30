package io.github.theprismsystem.savehalla.core.match

import java.text.Normalizer

/**
 * What a game's name and a RomM game's name are compared by when neither the file's hash nor its
 * game ID found it. It is the name without tags in brackets, extension, punctuation or article.
 */
object TitleKey {
    private val TAGS = Regex("""\([^)]*\)|\[[^]]*]""")
    private val EXTENSION = Regex("""\.[A-Za-z0-9]{2,4}$""")
    private val TRAILING_ARTICLE = Regex(""",\s*the\b""", RegexOption.IGNORE_CASE)
    private val LEADING_ARTICLE = Regex("""^\s*the\s+""", RegexOption.IGNORE_CASE)
    private val NOT_A_LETTER = Regex("""[^\p{L}\p{Nd}]""")
    private val LATIN_MARKS = Regex("""(?<=\p{IsLatin})\p{M}+""")
    private val BRACKETED = Regex("""\(([^)]*)\)""")
    private val RELEASE = Regex("""^[a-z0-9]{1,8}-([a-z0-9]+(?:_[a-z0-9]+)+?)(?:_v\d+)?\.[a-z0-9]{2,4}$""")
    private val REGIONS =
        setOf(
            "usa",
            "europe",
            "japan",
            "world",
            "korea",
            "asia",
            "australia",
            "brazil",
            "china",
            "france",
            "germany",
            "italy",
            "spain",
            "uk",
        )

    fun of(name: String): String =
        withoutAccents(name)
            .replace(EXTENSION, "")
            .replace(TAGS, " ")
            .replace(TRAILING_ARTICLE, "")
            .replace(LEADING_ARTICLE, "")
            .replace("&", " and ")
            .lowercase()
            .replace(NOT_A_LETTER, "")

    /**
     * As [of], for a file that may have a release name, such as `v-kirby_and_the_forgotten_land_v65536.nsp`:
     * the group's tag, the words with underscores and the version.
     */
    fun ofRelease(name: String): String = of(name.replace(RELEASE) { it.groupValues[1].replace('_', ' ') })

    /** Latin letters lose their accents (é to e). Marks on other scripts, such as kana's, stay. */
    private fun withoutAccents(name: String): String =
        Normalizer.normalize(
            Normalizer.normalize(name, Normalizer.Form.NFD).replace(LATIN_MARKS, ""),
            Normalizer.Form.NFC,
        )

    /** Whether games of the regions [one] and [other] can be the same. One without a region can be any. */
    fun sameRegion(
        one: Set<String>,
        other: Set<String>,
    ): Boolean = one.isEmpty() || other.isEmpty() || "world" in one + other || one.any { it in other }

    /** The regions named in round brackets, such as `(USA, Europe)`, lower-cased. */
    fun regions(name: String): Set<String> =
        BRACKETED
            .findAll(name)
            .flatMap { it.groupValues[1].split(',') }
            .map { it.trim().lowercase() }
            .filter { it in REGIONS }
            .toSet()
}
