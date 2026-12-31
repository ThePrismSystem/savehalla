package io.github.theprismsystem.savehalla.core.update

import org.junit.Test
import kotlin.test.assertEquals

internal fun release(
    tag: String,
    size: Long = 3,
    base: String = "https://example.com",
): Release {
    val version = checkNotNull(AppVersion.ofTag(tag))
    return Release(version.name, version.code, "", "", "$base/apk", "$base/sha", size)
}

class ReleaseTest {
    private fun versions(
        installed: String,
        vararg there: String,
    ) = there
        .map(::release)
        .newerThan(checkNotNull(AppVersion.ofTag(installed)).code)
        .map { it.version }

    @Test
    fun ordersByCodeAndNotByPlace() =
        assertEquals(
            listOf("0.1.0-alpha.12", "0.1.0-alpha.11"),
            versions("v0.1.0-alpha.10", "v0.1.0-alpha.9", "v0.1.0-alpha.8", "v0.1.0-alpha.12", "v0.1.0-alpha.11"),
        )

    @Test
    fun aStableVersionIsOfferedStableOnesOnly() =
        assertEquals(listOf("0.2.0"), versions("v0.1.0", "v0.2.0", "v0.3.0-alpha.1"))

    @Test
    fun anAlphaIsOfferedBoth() =
        assertEquals(listOf("0.2.0-beta.1", "0.1.0"), versions("v0.1.0-alpha.2", "v0.1.0", "v0.2.0-beta.1"))

    @Test
    fun notesJoinWrappedLinesAndDropMarkup() {
        val markdown =
            """
            Read [the guide](https://example.com/a) first.
            Then `go`.

            ### Added

            - One **big**
              thing, see [here](https://example.com).
            * Two

            ### Fixed
            - Three

            Last.

            [1.0]: https://example.com
            """.trimIndent()
        assertEquals(
            listOf(
                NoteLine.Paragraph("Read the guide first. Then go."),
                NoteLine.Heading("Added"),
                NoteLine.Item("One big thing, see here."),
                NoteLine.Item("Two"),
                NoteLine.Heading("Fixed"),
                NoteLine.Item("Three"),
                NoteLine.Paragraph("Last."),
            ),
            notesOf(markdown),
        )
    }

    @Test
    fun aLineRightUnderAHeadingIsItsOwn() =
        assertEquals(listOf(NoteLine.Heading("A"), NoteLine.Paragraph("b")), notesOf("# A\nb"))
}
