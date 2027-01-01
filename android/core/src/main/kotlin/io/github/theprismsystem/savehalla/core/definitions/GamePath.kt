package io.github.theprismsystem.savehalla.core.definitions

/** What a path can have of a game, as `{title_id}`. One with [digits] is that many hex digits. */
enum class GamePart(
    internal val digits: Int? = null,
) {
    TITLE_ID,

    /** The only part that can be more than one folder, as a 3DS title's `00040000/00033500` is. */
    SAVE_ID,

    /** The two halves of a title ID with 16 digits. */
    HIGH(HALF),
    LOW(HALF),

    /** A 3DS game's extra data, which has an ID of its own. */
    EXTDATA_ID(HALF),
    SERIAL,

    /** The name of the game's file without its ending. */
    STEM,
    PROFILE,

    /** A folder with a name that says nothing of the game. */
    FOLDER,
    ;

    internal fun holds(value: String): Boolean =
        value.split('/').let { folders ->
            (this == SAVE_ID || folders.size == 1) && folders.none { it.isEmpty() || it == "." || it == ".." }
        }
}

/**
 * What a title ID gives: itself, and for one of 16 digits its halves. A 3DS game also has the ID of the extra data
 * that sigil expects. Its update and its DLC would give the same one, and have no saves.
 */
internal fun partsOf(titleId: String): Map<GamePart, String> {
    val id = mapOf(GamePart.TITLE_ID to titleId)
    if (!TITLE.matches(titleId)) return id
    val high = titleId.take(HALF)
    val low = titleId.takeLast(HALF)
    val extra = if (high == GAME_3DS) mapOf(GamePart.EXTDATA_ID to "00" + low.dropLast(2).uppercase()) else emptyMap()
    return id + extra + mapOf(GamePart.HIGH to high.lowercase(), GamePart.LOW to low.lowercase())
}

private const val HALF = 8
private const val GAME_3DS = "00040000"
private val TITLE = Regex("[0-9A-Fa-f]{16}")

/**
 * A path with parts of a game in it, read both ways: from a game to its path, and from a path to its game. The
 * folders of [PathTemplate] are filled in before.
 */
class GamePath(
    private val template: String,
) {
    private val parts = PART.findAll(template).map { it to partOf(it.groupValues[1]) }.toList()

    /** The folder that holds the paths of all games. */
    val fixed: String =
        parts.firstOrNull()?.let { (found, _) -> template.take(found.range.first).substringBeforeLast('/', "") }
            ?: template

    /** How many levels below [fixed] the path ends. */
    val depth: Int = template.removePrefix(fixed).trim('/').count { it == '/' } + 1

    private val longest by lazy { pattern("+") }
    private val shortest by lazy { pattern("+?") }

    /** The path for the game with [values], or null when it lacks a part that the path has. */
    fun of(values: Map<GamePart, String>): String? {
        val usable = parts.all { (_, part) -> values[part]?.let(part::holds) == true }
        return if (usable) PART.replace(template) { values.getValue(partOf(it.groupValues[1])) } else null
    }

    /** The parts of the game that has [path], or null when none has, or when it could be more than one. */
    fun match(path: String): Map<GamePart, String>? {
        val found = longest.read(path)
        return found?.takeIf { it == shortest.read(path) && it.all { (part, value) -> part.holds(value) } }
    }

    private fun Regex.read(path: String): Map<GamePart, String>? =
        matchEntire(path)?.let { match ->
            parts
                .map { it.second }
                .distinct()
                .withIndex()
                .associate { (i, part) -> part to match.groupValues[i + 1] }
        }

    /** Each part is a group the first time, and has to be the same after that. */
    private fun pattern(repeat: String): Regex {
        val groups = parts.map { it.second }.distinct()
        val seen = mutableSetOf<GamePart>()
        var at = 0
        val text = StringBuilder()
        for ((found, part) in parts) {
            text.append(Regex.escape(template.substring(at, found.range.first)))
            val any = if (part == GamePart.SAVE_ID) ".$repeat" else "[^/]$repeat"
            val form = part.digits?.let { "[0-9A-Fa-f]{$it}" } ?: any
            text.append(if (seen.add(part)) "($form)" else "(?:\\${groups.indexOf(part) + 1})")
            at = found.range.last + 1
        }
        return Regex(text.append(Regex.escape(template.substring(at))).toString())
    }

    private companion object {
        val PART = Regex("\\{([a-z_]+)\\}")

        fun partOf(name: String): GamePart =
            requireNotNull(GamePart.entries.find { it.name.lowercase() == name }) { "A game has no {$name}" }
    }
}
