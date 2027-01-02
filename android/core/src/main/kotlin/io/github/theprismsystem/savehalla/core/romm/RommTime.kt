package io.github.theprismsystem.savehalla.core.romm

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException

/** RomM's timestamps, which come with or without a zone. One without is UTC. */
object RommTime {
    fun epochMs(text: String): Long? =
        read { OffsetDateTime.parse(text).toInstant() } ?: read { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC) }

    /** Whether the time [text] is later than [other]. False when either can't be read. */
    fun isAfter(
        text: String?,
        other: String?,
    ): Boolean {
        val mine = text?.let(::epochMs)
        val theirs = other?.let(::epochMs)
        return mine != null && theirs != null && mine > theirs
    }

    private fun read(parse: () -> Instant): Long? =
        try {
            parse().toEpochMilli()
        } catch (_: DateTimeParseException) {
            null
        }
}
