package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommPlatform
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** How many of RomM's games a read of its list has so far. */
data class CatalogProgress(
    val done: Int,
    val total: Int,
) {
    /** From 0 to 1. */
    val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
}

/**
 * The reads of RomM's list of games, which takes minutes for a large RomM. All syncs share one of these, so
 * they read the list once between them. A read that Android or the player stops leaves the systems it
 * finished, and the next one goes on from there.
 */
class CatalogReads(
    private val clock: () -> Long = System::currentTimeMillis,
    /** Told how far a read is, and null once it ends. */
    private val onProgress: (CatalogProgress?) -> Unit = {},
) {
    private val reading = Mutex()
    private val finished = ConcurrentHashMap<Int, Part>()

    private val failing = MutableStateFlow<RommException?>(null)

    /** Why the last read failed, or null when it didn't. The copy from before stays in use meanwhile. */
    val problem: StateFlow<RommException?> = failing

    /** As [problem]. Those that waited for the read fail with it, and don't ask RomM again. */
    internal var failure: RommException?
        get() = failing.value
        set(value) {
            failing.value = value
        }

    /** Whether RomM sent fewer games than it said it has, so the list should be read again before long. */
    @Volatile
    internal var isShort = false

    /** [block] once no other read is under way. */
    internal suspend fun <T> alone(block: suspend () -> T): T = reading.withLock { block() }

    /** Forgets what a stopped read left, as for another RomM server. */
    fun forget() = finished.clear()

    /**
     * The games of all [platforms], each read with [read], which tells how many games every page had. Without
     * [resume], what a stopped read left doesn't count.
     */
    internal suspend fun games(
        platforms: List<RommPlatform>,
        resume: Boolean,
        read: suspend (RommPlatform, (Int) -> Unit) -> List<CatalogRom>,
    ): List<CatalogRom> {
        if (!resume) forget()
        val total = platforms.sumOf { it.romCount }
        val done = AtomicInteger()
        val count = { games: Int -> onProgress(CatalogProgress(done.addAndGet(games).coerceAtMost(total), total)) }
        val turns = Semaphore(AT_ONCE)
        try {
            val games =
                coroutineScope {
                    platforms.map { async { turns.withPermit { part(it, count, read) } } }.awaitAll()
                }
            forget()
            return games.flatten()
        } finally {
            onProgress(null)
        }
    }

    private suspend fun part(
        platform: RommPlatform,
        count: (Int) -> Unit,
        read: suspend (RommPlatform, (Int) -> Unit) -> List<CatalogRom>,
    ): List<CatalogRom> {
        val left = finished[platform.id]?.takeIf { clock() - it.atMs < KEPT_MS }?.games
        if (left != null) count(left.size)
        return left ?: read(platform, count).also { finished[platform.id] = Part(it, clock()) }
    }

    private class Part(
        val games: List<CatalogRom>,
        val atMs: Long,
    )

    private companion object {
        /** How many systems are read at one time. */
        const val AT_ONCE = 3
        const val KEPT_MS = 10L * 60 * 1000
    }
}
