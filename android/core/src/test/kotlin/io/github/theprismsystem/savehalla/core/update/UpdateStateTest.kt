package io.github.theprismsystem.savehalla.core.update

import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateStateTest {
    private val eleven = release("v0.1.0-alpha.11")
    private val twelve = release("v0.1.0-alpha.12")
    private val handedOver =
        UpdateState(
            newer = listOf(twelve, eleven),
            installing = Installing("0.1.0-alpha.10", listOf(twelve, eleven), automatic = true),
        )

    @Test
    fun whatsNewShowsAfterAnAutomaticUpdateUntilItIsSeen() {
        val after = handedOver.afterStart(100_012, 5)
        assertEquals(UpdateState(whatsNew = WhatsNew("0.1.0-alpha.10", listOf(twelve, eleven), 5)), after)
        assertEquals(after, after.afterStart(100_012, 9))
    }

    @Test
    fun anUpdateThePlayerStartedShowsNothingAfter() {
        val asked = handedOver.copy(installing = handedOver.installing?.copy(automatic = false))
        assertEquals(UpdateState(), asked.afterStart(100_012, 5))
    }

    @Test
    fun anInstallThatDidNotHappenIsForgotten() =
        assertEquals(UpdateState(newer = listOf(twelve, eleven)), handedOver.afterStart(100_010, 5))

    @Test
    fun anInstallOfNothingShowsNothing() =
        assertNull(
            UpdateState(installing = Installing("", emptyList(), automatic = true)).afterStart(100_012, 5).whatsNew,
        )

    @Test
    fun aNewerInstalledVersionDropsOlderOnes() {
        val state = UpdateState(newer = listOf(twelve, eleven), refused = setOf(100_011, 100_012), asksFor = 100_011)
        assertEquals(
            UpdateState(newer = listOf(twelve), refused = setOf(100_012)),
            state.afterStart(100_011, 5),
        )
    }

    @Test
    fun whatWentWrongWithAVersionEndsOnceItRuns() {
        val failed = UpdateState(newer = listOf(twelve), problem = UpdateProblem.NOT_OURS)
        assertEquals(UpdateProblem.NOT_OURS, failed.afterStart(100_011, 5).problem)
        assertNull(failed.afterStart(100_012, 5).problem)
        val offline = failed.copy(problem = UpdateProblem.UNREACHABLE)
        assertEquals(UpdateProblem.UNREACHABLE, offline.afterStart(100_012, 5).problem)
    }

    @Test
    fun obtainiumAndStoresUpdateItThemselves() =
        listOf("dev.imranr.obtainium", "com.android.vending", "org.fdroid.fdroid").forEach {
            assertEquals(AutoBlock.OTHER_INSTALLER, autoBlock(false, it, "own"), it)
        }

    @Test
    fun aCopyThePlayerInstalledMayUpdateItself() =
        listOf(null, "own", "com.android.shell", "com.google.android.packageinstaller").forEach {
            assertNull(autoBlock(false, it, "own"), it)
        }

    @Test
    fun aHelperStartedByHandBlocks() {
        assertEquals(AutoBlock.RUN_SCRIPT, autoBlock(true, null, "own", mayInstall = false))
        assertEquals(AutoBlock.NOT_ALLOWED, autoBlock(false, null, "own", mayInstall = false))
        assertEquals(AutoBlock.ANDROID_ASKS, autoBlock(true, null, "own", androidAsks = true))
        assertEquals(AutoBlock.OTHER_INSTALLER, autoBlock(true, "com.android.vending", "own"))
    }

    private fun turn(
        on: Boolean = true,
        block: AutoBlock? = null,
        busy: InstallBlockers = blockers(),
    ) = runBlocking { autoTurn(on, block, busy) }

    private fun blockers(
        isOnScreen: Boolean = false,
        isUploading: Boolean = false,
        isSyncing: Boolean = false,
        emulatorRuns: Boolean = false,
    ) = InstallBlockers(isOnScreen, isUploading, isSyncing) { emulatorRuns }

    @Test
    fun anAutomaticUpdateWaitsForEachThingItWouldInterrupt() {
        assertEquals(AutoTurn.NOW, turn())
        assertEquals(AutoTurn.LATER, turn(busy = blockers(isOnScreen = true)))
        assertEquals(AutoTurn.LATER, turn(busy = blockers(isUploading = true)))
        assertEquals(AutoTurn.LATER, turn(busy = blockers(isSyncing = true)))
        assertEquals(AutoTurn.LATER, turn(busy = blockers(emulatorRuns = true)))
        // The player can still allow it.
        assertEquals(AutoTurn.LATER, turn(block = AutoBlock.NOT_ALLOWED))
        assertEquals(AutoTurn.NONE, turn(on = false))
        (AutoBlock.entries - AutoBlock.NOT_ALLOWED).forEach { assertEquals(AutoTurn.NONE, turn(block = it), "$it") }
    }
}
