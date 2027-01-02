package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.serialization.Serializable
import java.io.IOException

/** How long the device has been on, in [ms], and in which [boot]. A change of the device's clock changes neither. */
class Uptime(
    val boot: Int,
    val ms: Long,
)

/** What [CopyAges] keeps. It counts the time that passes, and knows when it first saw each copy, by its name. */
@Serializable
data class AgeNotes(
    /** The time counted so far. */
    val passedMs: Long = 0,
    /** The latest time the device's clock ever showed. */
    val latestMs: Long = 0,
    val boot: Int = 0,
    val uptimeMs: Long = 0,
    /** What [passedMs] was when each copy was first seen. */
    val seen: Map<String, Long> = emptyMap(),
)

/**
 * How old the safety copies are, in time that really passed. The device's clock can't tell that: a player can set it
 * months ahead for a game and back again, and it can start at a wrong date. So this counts the time the device is on,
 * which also runs while it sleeps.
 *
 * Only the clock tells how long the device was off. That counts for at most [MAX_OFF_MS] each time, and only as far as
 * the clock goes past the latest time it ever showed. So a clock set ahead and back adds next to nothing.
 */
class CopyAges(
    private val notes: JsonFileStore<AgeNotes>,
    private val uptime: () -> Uptime,
) {
    /** The age of each copy in [names], while the clock shows [now]. It is 0 for one that is new here. */
    internal fun of(
        names: List<String>,
        now: Long,
    ): Map<String, Long> {
        var counted = AgeNotes()
        change { all -> all.countedTo(uptime(), now).seeing(names).also { counted = it } }
        return names.associateWith { name -> counted.passedMs - (counted.seen[name] ?: counted.passedMs) }
    }

    /** The copy [from] has the name [to] now, and keeps its age. */
    internal fun rename(
        from: String,
        to: String,
    ) = change { all -> all.copy(seen = all.seen - from + listOfNotNull(all.seen[from]?.let { to to it })) }

    /** The copy [name] is as new at the next look. */
    internal fun forget(name: String) = change { it.copy(seen = it.seen - name) }

    /** Without the note, as on a full disk, the time since the last one counts at the next sync. */
    private fun change(block: (AgeNotes) -> AgeNotes) {
        try {
            notes.update(block)
        } catch (_: IOException) {
            // The copies stay longer, and a sync can go on.
        }
    }

    private fun AgeNotes.countedTo(
        up: Uptime,
        now: Long,
    ): AgeNotes {
        val isSameBoot = up.boot == boot && up.ms >= uptimeMs
        val on = if (isSameBoot) up.ms - uptimeMs else up.ms
        val off = if (isSameBoot) 0 else (now - latestMs - on).coerceIn(0, MAX_OFF_MS)
        return copy(
            passedMs = passedMs + on + off,
            latestMs = maxOf(latestMs, now),
            boot = up.boot,
            uptimeMs = up.ms,
        )
    }

    /** One that isn't there can be on an SD card that is out, so it stays known for a while. */
    private fun AgeNotes.seeing(names: List<String>): AgeNotes {
        val known = seen.filter { (name, at) -> name in names || passedMs - at < ABSENT_MS }
        return copy(seen = names.associateWith { passedMs } + known)
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1_000
        const val MAX_OFF_MS = DAY_MS
        const val ABSENT_MS = 90 * DAY_MS
    }
}
