package io.github.theprismsystem.savehalla.work

import android.content.Context
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.sees
import io.github.theprismsystem.savehalla.core.helper.seesBeforeWrite
import io.github.theprismsystem.savehalla.core.share.CopyOutcome
import io.github.theprismsystem.savehalla.core.share.OutOfReach
import io.github.theprismsystem.savehalla.core.share.SaveExchange
import io.github.theprismsystem.savehalla.core.share.SaveSharer
import io.github.theprismsystem.savehalla.core.share.ShareSide
import io.github.theprismsystem.savehalla.core.share.ShareTargets
import io.github.theprismsystem.savehalla.core.share.ShareTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** Copies saves from one emulator on this device to another. [onChange] hears of each that got a save. */
@DeviceOnly
class SaveShares(
    private val graph: SyncGraph,
    folder: File,
    private val onChange: (Set<String>) -> Unit,
) {
    private val tools = HelperShareTools(graph)
    private val exchange = SaveExchange(tools, folder)
    private val sharer =
        SaveSharer(graph.shared, graph.records, graph.settings::read, { graph.definitions }, tools, exchange)

    /** Who can use which save, by what the stores say now. */
    fun targets() = ShareTargets(graph.settings.read(), graph.records.read(), graph.shared.read(), graph.definitions)

    /** Gives each game that is kept the same its newest save in the emulators beside [pkg], or in all of them. */
    suspend fun run(pkg: String? = null): SaveSharer.Ran =
        alone(sharer.emulators(pkg)) { sharer.run(pkg) }.also { onChange(it.changed) }

    /** Copies the save of the game at [path] from one emulator to each in [to], once. */
    suspend fun copy(
        path: String,
        from: String,
        to: List<String>,
    ): Map<String, CopyOutcome> =
        alone(to + from) { exchange.copy(path, from, to) }.also { outcomes ->
            onChange(outcomes.filterValues { it == CopyOutcome.Copied }.keys)
        }

    /** Keeps the save of the game at [path] the same from now on. True when the player has to choose the save first. */
    suspend fun keepSame(
        path: String,
        from: String,
    ): Boolean {
        val settings = graph.settings.update { it.copy(sameSaves = it.sameSaves.with(path, true)) }
        run(from)
        return path in graph.shared.read().openQuestions(settings)
    }

    /** The player chose the save of [pkg], which had [hash], for the game at [path] over those with
     * the hashes in [over]. The next run copies it. */
    fun answer(
        path: String,
        pkg: String,
        hash: String,
        over: Set<String>,
    ) = sharer.answer(path, pkg, hash, over)

    /**
     * [block] while nothing else works on the saves of [packages], nor copies any. It takes all locks or none, as
     * a long upload of one emulator must not hold up the start of another.
     */
    private suspend fun <T> alone(
        packages: List<String>,
        block: suspend () -> T,
    ): T {
        val keys = packages.flatMap(graph::lockKeys).toSet() + SHARES
        while (true) {
            graph.locks.aloneWithin(keys, 0) { listOf(block()) }?.let { return it.single() }
            delay(RETRY_MS)
        }
    }

    private companion object {
        /** The lock of the folder that holds saves on their way. */
        const val SHARES = "shares"
        const val RETRY_MS = 300L
    }
}

/** Reaches each emulator's saves through a session of the helper for that one alone. */
@DeviceOnly
private class HelperShareTools(
    private val graph: SyncGraph,
) : ShareTools {
    override suspend fun <T> with(
        pkg: String,
        block: suspend (ShareSide) -> T,
    ): T =
        withContext(Dispatchers.IO) {
            val without = { throw OutOfReach(if (graph.romm() == null) SIGN_IN else NO_HELPER) }
            graph.withTools(pkg, without) { tools, session ->
                block(
                    ShareSide(
                        pkg,
                        tools.puller,
                        tools.collector,
                        tools.access,
                        { toWrite ->
                            val builds = graph.sharing(pkg)
                            if (toWrite) session.seesBeforeWrite(builds) else session.sees(builds)
                        },
                    ) { tools.sync.glance(pkg, tools.access) },
                )
            }
        }

    private companion object {
        const val SIGN_IN = "Sign in to RomM, then try again."
        const val NO_HELPER = "The root helper is not running. Start it on the Status screen, then try again."
    }
}

/** Each emulator with the game at [path], as in [pkg], goes back to its own saves in RomM. What it has now goes up. */
@DeviceOnly
suspend fun SyncGraph.keepSeparate(
    context: Context,
    path: String,
    pkg: String? = null,
) {
    val had = shares.targets().playing(path) + setOfNotNull(pkg)
    val settings = settings.update { it.copy(sameSaves = it.sameSaves.with(path, false)) }
    shares.run(pkg)
    had.filter(settings::backsUp).forEach { SyncEmulatorWorker.enqueue(context, it, check = true) }
}
