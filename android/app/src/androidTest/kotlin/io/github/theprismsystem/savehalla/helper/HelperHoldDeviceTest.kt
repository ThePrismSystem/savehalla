package io.github.theprismsystem.savehalla.helper

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.core.helper.Ack
import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.helper.RemoveFile
import io.github.theprismsystem.savehalla.core.helper.Resume
import io.github.theprismsystem.savehalla.core.helper.Running
import io.github.theprismsystem.savehalla.core.helper.RunningPackages
import io.github.theprismsystem.savehalla.core.helper.Stat
import io.github.theprismsystem.savehalla.core.helper.StatResult
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.core.helper.sees
import io.github.theprismsystem.savehalla.core.helper.seesBeforeWrite
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Needs the helper running as root and the stand-in emulator installed. scripts/device-test.sh does both. */
@RunWith(AndroidJUnit4::class)
class HelperHoldDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var session: HelperSession

    @Before
    fun connect() =
        runBlocking {
            session = requireNotNull(HelperClient(context).connect(scope)) { "No helper; run scripts/device-test.sh" }
            val hello = session.call { Hello(it, HelperProtocol.VERSION, 1, listOf(context.packageName, FAKE)) }.first
            assertIs<HelloOk>(hello)
            shell("am force-stop $FAKE")
            session.call { RemoveFile(it, SAVE) }
            assertNull(saveSize())
            assertIs<Ok>(session.call { Watch(it, listOf(FAKE), hold = listOf(FAKE)) }.first)
            Unit
        }

    @After
    fun close() =
        runBlocking {
            session.call { Watch(it, listOf(FAKE)) }
            session.close()
            scope.cancel()
            shell("am force-stop $FAKE")
            Unit
        }

    @Test
    fun coldStartIsHeldUntilResumed() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                val held = next(EventType.HELD)
                shell("am start -n $FAKE/.WriteSavesActivity")
                val pid = held.await().pid
                assertIs<Ok>(session.call { Ack(it, FAKE, pid) }.first)
                // Other tests' running checks add their packages to the helper's watch, so only FAKE's presence counts.
                assertTrue(FAKE in assertIs<RunningPackages>(session.call { Running(it) }.first).packages)
                // The signal that stops it takes a moment to reach a process that is on a core.
                while (state(pid) != "T") delay(POLL_MS)
                // Held all along, and still once the helper would have let an unanswered start go.
                val until = System.currentTimeMillis() + PAST_ANSWER_MS
                while (System.currentTimeMillis() < until) {
                    assertEquals("T", state(pid))
                    assertNull(saveSize())
                    delay(POLL_MS)
                }
                val released = next(EventType.RELEASED)
                assertIs<Ok>(session.call { Resume(it, FAKE, pid) }.first)
                assertEquals(pid, released.await().pid)
                while (saveSize() == null) delay(POLL_MS)
            }
        }

    @Test
    fun whatIsLeftOfAnEmulatorThatClosedItselfEnds() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                session.call { Watch(it, listOf(FAKE)) }
                // Android can end a process that nothing shows at any time, and then there is nothing left to end.
                do {
                    val ended = next(EventType.ENDED)
                    shell("am start -n $FAKE/.WriteSavesActivity")
                    assertEquals(FAKE, ended.await().pkg)
                } while (shell("pidof $FAKE").isBlank())
                // Reading its saves leaves it. Before they are written, it ends.
                assertFalse(session.sees(FAKE))
                assertTrue(shell("pidof $FAKE").isNotBlank(), "a look ended the process")
                assertFalse(session.seesBeforeWrite(setOf(FAKE)))
                assertEquals("", shell("pidof $FAKE").trim())
            }
        }

    @Test
    fun holdsSurviveARunningCheck(): Unit =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                val other = requireNotNull(HelperClient(context).connect(scope))
                try {
                    other.call { Hello(it, HelperProtocol.VERSION, 1, listOf(context.packageName, FAKE)) }
                    other.sees(context.packageName)
                } finally {
                    other.close()
                }
                val held = next(EventType.HELD)
                shell("am start -n $FAKE/.WriteSavesActivity")
                val pid = held.await().pid
                assertIs<Ok>(session.call { Resume(it, FAKE, pid) }.first)
            }
        }

    @Test
    fun unansweredHoldResumesByItself() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                val held = next(EventType.HELD)
                val released = next(EventType.RELEASED)
                shell("am start -n $FAKE/.WriteSavesActivity")
                val pid = held.await().pid
                val gone = released.await()
                assertEquals(pid, gone.pid)
                assertNotEquals("T", state(pid))
            }
        }

    private fun CoroutineScope.next(type: EventType): Deferred<HelperEvent> =
        async(start = CoroutineStart.UNDISPATCHED) { session.events.first { it.pkg == FAKE && it.type == type } }

    /** The process's state letter from /proc, read as the shell, which can see every app's processes. */
    private fun state(pid: Int): String = shell("cat /proc/$pid/stat").substringAfter(") ").take(1)

    private suspend fun saveSize(): Long? = (session.call { Stat(it, SAVE) }.first as? StatResult)?.entry?.size

    private fun shell(command: String): String {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes().decodeToString() }
    }

    private companion object {
        const val FAKE = "io.github.theprismsystem.savehalla.fakeemulator"
        const val SAVE = "/storage/emulated/0/Android/data/$FAKE/files/GC/USA/Card A/01-GSHE-SaveHalla.gci"
        const val TIMEOUT_MS = 30_000L
        const val PAST_ANSWER_MS = 4_000L
        const val POLL_MS = 200L

        init {
            check(BuildConfig.DEBUG) { "Device tests run against the debug build" }
        }
    }
}
