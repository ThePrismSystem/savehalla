package io.github.theprismsystem.savehalla.start

import io.github.theprismsystem.savehalla.core.helper.Failure
import io.github.theprismsystem.savehalla.core.helper.FailureCode
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.files.FakeHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HelperLauncherTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = Files.createTempDirectory("launch").toFile()
    private val helpers = mutableListOf<FakeHelper>()
    private var now = 0L
    private var connects = 0
    private var stops = 0

    /** The version of the helper listening now, or null when none is. */
    private var running: Long? = null

    private var inTheWay: String? = null

    /** The protocol the helper listening now speaks. */
    private var protocol = HelperProtocol.VERSION
    private var seesApps = true

    private inner class FakeStarter(
        override val id: String,
        private val isAvailable: Boolean = true,
        private val result: StartResult = StartResult.Sent,
        private val startsVersion: Long? = APP_VERSION,
        private val throws: RuntimeException? = null,
    ) : Starter {
        val commands = mutableListOf<String>()

        var cleanedUp = 0

        override suspend fun available() = isAvailable

        override suspend fun started() {
            cleanedUp++
        }

        override suspend fun start(command: String): StartResult {
            commands += command
            throws?.let { throw it }
            if (result == StartResult.Sent) {
                running = startsVersion
                protocol = HelperProtocol.VERSION
            }
            return result
        }
    }

    private fun connect(): HelperSession? {
        connects++
        val version = running ?: return null
        val helper =
            FakeHelper(root, emptySet(), scope, version, refusal = ::refusal, onStop = {
                stops++
                running = null
            })
        helpers += helper
        return helper.session
    }

    private fun refusal(hello: Hello): Failure? =
        when {
            hello.protocol != protocol -> Failure(hello.id, FailureCode.WRONG_PROTOCOL, "helper speaks $protocol")
            !seesApps -> Failure(hello.id, FailureCode.APPS_HIDDEN, "hidden")
            else -> null
        }

    private fun launcher(vararg starters: Starter) =
        HelperLauncher(
            starters = starters.toList(),
            connection = Connection({ connect() }) { inTheWay },
            appVersionCode = APP_VERSION,
            packages = { listOf("org.dolphinemu.dolphinemu") },
            command = { "start with $it" },
            timing = Timing({ now }) { now += it },
        )

    @AfterTest
    fun cleanUp() {
        helpers.forEach { it.close() }
        scope.cancel()
        root.deleteRecursively()
    }

    private val waiting = StartResult.NeedsPlayer(StartFile.PATH)

    @Test
    fun theStartFileIsForADeviceWithNoOtherStarter() =
        runBlocking {
            val script = FakeStarter(StartFile.STARTER, result = waiting)
            val su = FakeStarter("su", isAvailable = false)
            val asked = launcher(script, su).ensureRunning("su", byPlayer = true)
            assertEquals(LaunchResult.NeedsPlayer(StartFile.PATH), asked)
            assertEquals(listOf("start with script"), script.commands)
        }

    @Test
    fun aFailedStarterKeepsItsReasonAndMakesNoStartFile() =
        runBlocking {
            val script = FakeStarter(StartFile.STARTER, result = waiting)
            val su = FakeStarter("su", result = StartResult.Failed("no binary"))
            listOf(false, true).forEach { byPlayer ->
                val result = launcher(script, su).ensureRunning("su", byPlayer)
                assertEquals(LaunchResult.Failed("su", "no binary"), result)
            }
            assertEquals(emptyList(), script.commands)
            // The button beside the reason asks for the file.
            val file = launcher(script, su).ensureRunning(StartFile.STARTER, byPlayer = true)
            assertEquals(LaunchResult.NeedsPlayer(StartFile.PATH), file)
        }

    @Test
    fun withoutThePlayerNoStartFileIsMade() =
        runBlocking {
            val su = FakeStarter("su")
            val script = FakeStarter(StartFile.STARTER, result = waiting)
            assertEquals(LaunchResult.NeedsTap, launcher(su, script).ensureRunning(StartFile.STARTER))
            assertEquals(LaunchResult.NeedsTap, launcher(script).ensureRunning(null))
            assertEquals(emptyList(), script.commands + su.commands)
        }

    @Test
    fun scriptStarterIsNotUsedWhenAnotherStartsTheHelper() =
        runBlocking {
            val script = FakeStarter(StartFile.STARTER, result = waiting)
            val thor = FakeStarter("thor")
            assertIs<LaunchResult.Running>(launcher(script, thor).ensureRunning(null, byPlayer = true))
            assertEquals(emptyList(), script.commands)
        }

    @Test
    fun scriptPreferredAsksThePlayerWithoutTryingRoot() =
        runBlocking {
            val su = FakeStarter("su")
            val script = FakeStarter(StartFile.STARTER, result = waiting)
            val launcher = launcher(su, script)
            assertIs<LaunchResult.NeedsPlayer>(launcher.ensureRunning(StartFile.STARTER, byPlayer = true))
            assertIs<LaunchResult.NeedsPlayer>(launcher.restart(StartFile.STARTER))
            assertEquals(emptyList(), su.commands)
        }

    @Test
    fun anOldHelperStopsAlsoWhenOnlyThePlayerCanStartTheNextOne() =
        runBlocking {
            running = APP_VERSION - 1
            val script = FakeStarter(StartFile.STARTER, result = waiting)
            assertEquals(LaunchResult.NeedsTap, launcher(script).ensureRunning(StartFile.STARTER))
            assertEquals(1, stops)
            assertEquals(emptyList(), script.commands)
        }

    @Test
    fun aHelperFromTheMenuCleansUpAsSoonAsItIsSeen() =
        runBlocking {
            val script = FakeStarter(StartFile.STARTER, result = waiting)
            assertEquals(null, launcher(script).running())
            assertEquals(0, script.cleanedUp)
            running = APP_VERSION
            assertIs<LaunchResult.Running>(launcher(script).attach())
            assertEquals(1, script.cleanedUp)
        }

    @Test
    fun usesRunningHelper() =
        runBlocking {
            running = APP_VERSION
            val thor = FakeStarter("thor")
            val result = assertIs<LaunchResult.Running>(launcher(thor).ensureRunning(null))
            assertEquals(APP_VERSION, result.hello.helperVersionCode)
            assertEquals(emptyList(), thor.commands)
        }

    @Test
    fun runningReportsTheHelperWithoutStartingOne() =
        runBlocking {
            val thor = FakeStarter("thor")
            assertEquals(null, launcher(thor).running())
            running = APP_VERSION
            assertEquals(APP_VERSION, launcher(thor).running()?.helperVersionCode)
            assertEquals(emptyList(), thor.commands)
        }

    @Test
    fun restartStopsTheHelperAndStartsAnother() =
        runBlocking {
            running = APP_VERSION
            val thor = FakeStarter("thor")
            assertIs<LaunchResult.Running>(launcher(thor).restart(null))
            assertEquals(1, stops)
            assertEquals(listOf("start with thor"), thor.commands)
        }

    @Test
    fun olderProtocolHelperIsRestarted() =
        runBlocking {
            running = APP_VERSION
            protocol = HelperProtocol.VERSION - 1
            val thor = FakeStarter("thor")
            assertIs<LaunchResult.Running>(launcher(thor).ensureRunning(null))
            assertEquals(1, stops)
            assertEquals(listOf("start with thor"), thor.commands)
        }

    @Test
    fun restartsAHelperFromAnotherVersion() =
        runBlocking {
            running = APP_VERSION - 1
            val thor = FakeStarter("thor")
            val result = assertIs<LaunchResult.Running>(launcher(thor).ensureRunning(null))
            assertEquals(1, stops)
            assertEquals(listOf("start with thor"), thor.commands)
            assertEquals(APP_VERSION, result.hello.helperVersionCode)
        }

    @Test
    fun prefersThorServiceWhenAvailable() =
        runBlocking {
            val su = FakeStarter("su")
            val thor = FakeStarter("thor")
            assertIs<LaunchResult.Running>(launcher(su, thor).ensureRunning(null))
            assertEquals(listOf("start with thor"), thor.commands)
            assertEquals(emptyList(), su.commands)
        }

    @Test
    fun preferredStarterGoesFirst() =
        runBlocking {
            val su = FakeStarter("su")
            val thor = FakeStarter("thor")
            assertIs<LaunchResult.Running>(launcher(su, thor).ensureRunning("su"))
            assertEquals(listOf("start with su"), su.commands)
            assertEquals(emptyList(), thor.commands)
        }

    @Test
    fun fallsBackToSu() =
        runBlocking {
            val su = FakeStarter("su")
            val thor = FakeStarter("thor", isAvailable = false)
            assertIs<LaunchResult.Running>(launcher(su, thor).ensureRunning(null))
            assertEquals(listOf("start with su"), su.commands)
        }

    @Test
    fun failedStarterFallsBackToTheNext() =
        runBlocking {
            val su = FakeStarter("su")
            val thor = FakeStarter("thor", result = StartResult.Failed("binder died"))
            assertIs<LaunchResult.Running>(launcher(su, thor).ensureRunning(null))
            assertEquals(listOf("start with su"), su.commands)
        }

    @Test
    fun aHelperThatSeesNoOtherAppsIsStoppedAndNamed() =
        runBlocking {
            seesApps = false
            val failed = assertIs<LaunchResult.Failed>(launcher(FakeStarter("su")).ensureRunning(null))
            assertEquals("su", failed.starter)
            assertEquals(1, stops)
            assertEquals(null, running)
        }

    @Test
    fun failureIsReported() =
        runBlocking {
            val thor = FakeStarter("thor", result = StartResult.Failed("binder died"))
            assertEquals(LaunchResult.Failed("thor", "binder died"), launcher(thor).ensureRunning(null))
        }

    @Test
    fun thorStarterRuntimeErrorIsFailed(): Unit =
        runBlocking {
            // A firmware update could add a caller check that the Thor's root service throws as a SecurityException.
            val thor = FakeStarter("thor", throws = SecurityException("not allowed"))
            assertEquals(LaunchResult.Failed("thor", "not allowed"), launcher(thor).ensureRunning(null))
            // The next starter still gets its turn.
            val su = FakeStarter("su")
            assertIs<LaunchResult.Running>(
                launcher(FakeStarter("thor", throws = IllegalStateException()), su).ensureRunning("thor"),
            )
        }

    @Test
    fun noRootWhenNoStarterAvailable() =
        runBlocking {
            val result = launcher(FakeStarter("su", isAvailable = false), FakeStarter("thor", isAvailable = false))
            assertEquals(LaunchResult.NoRoot, result.ensureRunning(null))
        }

    @Test
    fun deniedIsReported() =
        runBlocking {
            val thor = FakeStarter("thor", isAvailable = false)
            assertEquals(
                LaunchResult.Denied,
                launcher(FakeStarter("su", result = StartResult.Denied), thor).ensureRunning(null),
            )
        }

    @Test
    fun noReplyAfterTenSeconds() =
        runBlocking {
            val thor = FakeStarter("thor", startsVersion = null)
            assertEquals(LaunchResult.NoReply("thor"), launcher(thor).ensureRunning(null))
            // It kept looking until about ten seconds had passed, then gave up.
            assertTrue(connects > 2)
            assertTrue(now in WAIT_MS until WAIT_MS + POLL_ALLOWANCE_MS, "gave up at $now ms")
        }

    @Test
    fun helperOfAnotherVersionAfterStartIsNotUsed() =
        runBlocking {
            val thor = FakeStarter("thor", startsVersion = APP_VERSION - 1)
            assertEquals(LaunchResult.NoReply("thor"), launcher(thor).ensureRunning(null))
            assertTrue(helpers.isNotEmpty())
        }

    @Test
    fun attachStartsNoHelperAndLeavesAnotherVersionAlone() =
        runBlocking {
            val thor = FakeStarter("thor")
            assertEquals(null, launcher(thor).attach())
            running = APP_VERSION + 1
            assertEquals(null, launcher(thor).attach())
            assertEquals(emptyList(), thor.commands)
            assertEquals(0, stops)
        }

    @Test
    fun anAppWithTheHelpersNameIsNamed() =
        runBlocking {
            inTheWay = "org.squatter"
            val thor = FakeStarter("thor")
            assertEquals(LaunchResult.NameTaken("org.squatter"), launcher(thor).ensureRunning(null))
            assertEquals(emptyList(), thor.commands)
        }

    @Test
    fun startersCleanUpOnceTheHelperRuns() =
        runBlocking {
            val silent = FakeStarter("thor", startsVersion = null)
            launcher(silent).ensureRunning(null)
            assertEquals(0, silent.cleanedUp)
            running = APP_VERSION
            launcher(silent).ensureRunning(null)
            assertEquals(1, silent.cleanedUp)
        }

    private companion object {
        const val APP_VERSION = 7L
        const val WAIT_MS = 10_000L
        const val POLL_ALLOWANCE_MS = 1_000L
    }
}
