package io.github.theprismsystem.savehalla.core.update

import kotlinx.serialization.Serializable

/** A release of SaveHalla on GitHub. [notes] is its section of the changelog, as Markdown. */
@Serializable
data class Release(
    val version: String,
    val code: Long,
    /** When it was published, as GitHub writes a time. */
    val publishedAt: String,
    val notes: String,
    val apkUrl: String,
    val sha256Url: String,
    val size: Long,
)

/**
 * The releases a player on the version with the code [installed] can update to, the newest first. GitHub
 * sorts the releases of one day by name, so its order isn't used. A player on a stable version gets stable
 * ones only.
 */
fun List<Release>.newerThan(installed: Long): List<Release> =
    filter { it.code > installed && (!AppVersion.isStable(installed) || AppVersion.isStable(it.code)) }
        .sortedByDescending { it.code }

/** A line of a release's notes, as the changelog screen shows it. */
sealed interface NoteLine {
    val text: String

    data class Heading(
        override val text: String,
    ) : NoteLine

    data class Item(
        override val text: String,
    ) : NoteLine

    data class Paragraph(
        override val text: String,
    ) : NoteLine
}

private val LINK = Regex("""\[([^]]*)]\([^)]*\)""")
private val REFERENCE = Regex("""^\[[^]]+]:\s.*""")

/** The headings, items and paragraphs of [markdown], each on one line and without markup. */
fun notesOf(markdown: String): List<NoteLine> {
    val lines = mutableListOf<NoteLine>()
    var open = false
    markdown.lines().map { it.trim() }.filterNot(REFERENCE::matches).forEach { line ->
        val before = lines.lastOrNull()
        when {
            line.isEmpty() -> open = false
            line.startsWith("#") -> {
                lines += NoteLine.Heading(plain(line.trimStart('#')))
                open = false
            }
            line.startsWith("- ") || line.startsWith("* ") -> {
                lines += NoteLine.Item(plain(line.drop(2)))
                open = true
            }
            open && before != null -> lines[lines.lastIndex] = before.with(plain(line))
            else -> {
                lines += NoteLine.Paragraph(plain(line))
                open = true
            }
        }
    }
    return lines
}

private fun NoteLine.with(more: String): NoteLine =
    when (this) {
        is NoteLine.Heading -> this
        is NoteLine.Item -> NoteLine.Item("$text $more")
        is NoteLine.Paragraph -> NoteLine.Paragraph("$text $more")
    }

private fun plain(text: String): String =
    text
        .replace(LINK, "$1")
        .replace("`", "")
        .replace("**", "")
        .trim()
