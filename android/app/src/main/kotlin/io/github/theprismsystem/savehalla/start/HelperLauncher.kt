package io.github.theprismsystem.savehalla.start

import io.github.theprismsystem.savehalla.core.helper.Failure
import io.github.theprismsystem.savehalla.core.helper.FailureCode
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperResponse
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.Stop
import io.github.theprismsystem.savehalla.core.start.StartFile
import kotlinx.coroutines.delay
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

sealed interface LaunchResult {
    data class Running(
        val session: HelperSession,
        val hello: HelloOk,
    ) : LaunchResult

    /** No starter exists on this device. */
    data object NoRoot : LaunchResult

    data object Denied : LaunchResult

    data class Failed(
        val starter: String,
        val reason: String,
    ) : LaunchResult

    /** The start command went out, but no helper of this version answered within 10 seconds. */
    data class NoReply(
        val starter: String,
    ) : LaunchResult

    /** [app] listens at the helper's name, so no helper can. */
    data class NameTaken(
        val app: String,
    ) : LaunchResult

    /**
     * Nothing here can start the helper by itself, so the player runs the start file at [path]
     * from the firmware's menu.
     */
    data class NeedsPlayer(
        val path: String,
    ) : LaunchResult
}

/** How the launcher reaches a helper. After a [connect] found none, [inTheWay] is the app that has its name. */
class Connection(
    val connect: suspend () -> HelperSession?,
    val inTheWay: () -> String? = { null },
)

/** The clock and the wait the launcher polls with. Tests pass their own. */
class Timing(
    val now: () -> Long,
    val sleep: suspend (Long) -> Unit,
) {
    companion object {
        val REAL = Timing(System::currentTimeMillis) { delay(it) }
    }
}

/**
 * Makes sure a helper of the app's own version is running. It uses one that is, and stops one of
 * another version. If none is left, it tries the preferred starter, then the Thor service, then su.
 * Last, it writes the start file for the player to run.
 */
class HelperLauncher(
    private val starters: List<Starter>,
    private val connection: Connection,
    private val appVersionCode: Long,
    private val packages: () -> List<String>,
    private val command: (starter: String) -> String,
    private val timing: Timing = Timing.REAL,
) {
    suspend fun ensureRunning(preferred: String?): LaunchResult {
        val current = connection.connect()
        val hello = current?.let { greet(it).ofVersion(appVersionCode) }
        val launched =
            if (current != null && hello != null) {
                LaunchResult.Running(current, hello)
            } else {
                current?.let { retire(it) }
                connection.inTheWay()?.let { LaunchResult.NameTaken(it) } ?: start(preferred)
            }
        if (launched is LaunchResult.Running) starters.forEach { it.started() }
        return launched
    }

    /** The helper of this version that already runs, or null. It starts none. */
    suspend fun attach(): LaunchResult.Running? {
        val session = connection.connect() ?: return null
        val hello = greet(session).ofVersion(appVersionCode)
        if (hello == null) session.close()
        return hello?.let { LaunchResult.Running(session, it) }
    }

    /** Stops the running helper, if any, and starts a new one. */
    suspend fun restart(preferred: String?): LaunchResult {
        connection.connect()?.let { retire(it) }
        return start(preferred)
    }

    private suspend fun start(preferred: String?): LaunchResult {
        var last: LaunchResult = LaunchResult.NoRoot
        for (starter in starters.inOrder(preferred).filter { it.available() }) {
            last = attempt(starter)
            if (last is LaunchResult.Running || last is LaunchResult.NeedsPlayer || last == LaunchResult.Denied) break
        }
        return last
    }

    private suspend fun attempt(starter: Starter): LaunchResult =
        when (val result = startWith(starter)) {
            StartResult.Sent -> awaitHelper(starter.id)
            StartResult.Denied -> LaunchResult.Denied
            is StartResult.Failed -> LaunchResult.Failed(starter.id, result.reason)
            is StartResult.NeedsPlayer -> LaunchResult.NeedsPlayer(result.path)
        }

    /** [starter]'s answer. One that throws, as a firmware's service might, has failed. */
    private suspend fun startWith(starter: Starter): StartResult =
        runCatching { starter.start(command(starter.id)) }.getOrElse { e ->
            if (e !is RuntimeException || e is CancellationException) throw e
            StartResult.Failed(e.message ?: e.javaClass.simpleName)
        }

    private suspend fun awaitHelper(starter: String): LaunchResult {
        val deadline = timing.now() + WAIT_MS
        while (timing.now() < deadline) {
            timing.sleep(POLL_MS)
            val session = connection.connect() ?: continue
            val result = answered(session, greet(session), starter)
            if (result != null) return result
        }
        return LaunchResult.NoReply(starter)
    }

    /** What [answer] of a helper that [starter] started means. Null while an old one still answers. */
    private suspend fun answered(
        session: HelperSession,
        answer: HelperResponse?,
        starter: String,
    ): LaunchResult? {
        val hello = answer.ofVersion(appVersionCode)
        return when {
            hello != null -> LaunchResult.Running(session, hello)
            answer is Failure && answer.code == FailureCode.APPS_HIDDEN ->
                LaunchResult.Failed(starter, answer.message).also { retire(session) }
            else -> null.also { session.close() }
        }
    }

    /** The helper's answer to a greeting, or null when it went away. */
    private suspend fun greet(session: HelperSession): HelperResponse? =
        try {
            session.call { Hello(it, HelperProtocol.VERSION, appVersionCode, packages()) }.first
        } catch (_: IOException) {
            null
        }

    /** Stops a helper of another version and waits for its socket to go. */
    private suspend fun retire(session: HelperSession) {
        try {
            session.call { Stop(it) }
        } catch (_: IOException) {
            // It went away by itself.
        }
        session.close()
        repeat(RETIRE_POLLS) {
            val still = connection.connect() ?: return
            still.close()
            timing.sleep(POLL_MS)
        }
    }

    private companion object {
        const val WAIT_MS = 10_000L
        const val POLL_MS = 250L
        const val RETIRE_POLLS = 8
    }
}

/** This answer, when it is the greeting of a helper of [version]. */
private fun HelperResponse?.ofVersion(version: Long): HelloOk? =
    (this as? HelloOk)?.takeIf { it.helperVersionCode == version }

/** The running helper's greeting, without starting one. Null when none of this version runs. */
suspend fun HelperLauncher.running(): HelloOk? = attach()?.also { it.session.close() }?.hello

/** The order to try starters in: [preferred], the Thor's service, su, and last the start file. */
private fun List<Starter>.inOrder(preferred: String?): List<Starter> =
    sortedWith(compareBy({ it.id != preferred }, { it.id == StartFile.STARTER }, { it.id != THOR }))

private const val THOR = "thor"
