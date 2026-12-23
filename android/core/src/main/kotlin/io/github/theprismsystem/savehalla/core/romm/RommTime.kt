package io.github.theprismsystem.savehalla.core.romm

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException

/** RomM's timestamps, which come with or without a zone; one without is UTC. */
object RommTime {
    fun epochMs(text: String): Long? =
        read { OffsetDateTime.parse(text).toInstant() } ?: read { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC) }

    private fun read(parse: () -> Instant): Long? =
        try {
            parse().toEpochMilli()
        } catch (_: DateTimeParseException) {
            null
        }
}
