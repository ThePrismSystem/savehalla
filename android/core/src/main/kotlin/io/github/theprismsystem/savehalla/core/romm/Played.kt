package io.github.theprismsystem.savehalla.core.romm

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * When a save was last played and in which emulator. RomM knows only when it got the save, so each upload
 * carries this as a label, `Played 2026-12-31 17:05 UTC in Azahar`, which RomM's own pages show too.
 */
data class Played(
    val atMs: Long,
    val emulator: String,
) {
    val label: String get() = "Played ${TIME.format(
        Instant.ofEpochMilli(atMs).atOffset(ZoneOffset.UTC),
    )} UTC in $emulator"

    companion object {
        private val TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
        private val LABEL = Regex("""Played (\d{4}-\d\d-\d\d \d\d:\d\d) UTC in (.+)""")

        fun isLabel(label: String): Boolean = LABEL.matches(label)

        /** What [labels] say, some of which the player can have written. */
        fun from(labels: List<String>): Played? =
            labels.firstNotNullOfOrNull { label ->
                LABEL.matchEntire(label)?.destructured?.let { (at, name) -> of(at, name) }
            }

        private fun of(
            at: String,
            emulator: String,
        ): Played? =
            try {
                Played(LocalDateTime.parse(at, TIME).toInstant(ZoneOffset.UTC).toEpochMilli(), emulator)
            } catch (_: DateTimeParseException) {
                null
            }
    }
}
