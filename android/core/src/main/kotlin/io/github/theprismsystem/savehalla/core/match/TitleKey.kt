package io.github.theprismsystem.savehalla.core.match

/**
 * What a game's name and a RomM game's name are compared by when neither the file's hash nor its
 * game ID found it: the name without tags in brackets, extension, punctuation or article.
 */
object TitleKey {
    private val TAGS = Regex("""\([^)]*\)|\[[^]]*]""")
    private val EXTENSION = Regex("""\.[A-Za-z0-9]{2,4}$""")
    private val TRAILING_ARTICLE = Regex(""",\s*the\b""", RegexOption.IGNORE_CASE)
    private val LEADING_ARTICLE = Regex("""^\s*the\s+""", RegexOption.IGNORE_CASE)
    private val NOT_A_LETTER = Regex("""[^\p{L}\p{Nd}]""")
    private val BRACKETED = Regex("""\(([^)]*)\)""")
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
        name
            .replace(EXTENSION, "")
            .replace(TAGS, " ")
            .replace(TRAILING_ARTICLE, "")
            .replace(LEADING_ARTICLE, "")
            .replace("&", " and ")
            .lowercase()
            .replace(NOT_A_LETTER, "")

    /** The regions named in round brackets, such as `(USA, Europe)`, lower-cased. */
    fun regions(name: String): Set<String> =
        BRACKETED
            .findAll(name)
            .flatMap { it.groupValues[1].split(',') }
            .map { it.trim().lowercase() }
            .filter { it in REGIONS }
            .toSet()
}
