package io.github.theprismsystem.savehalla.core.update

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
        assertEquals(AutoBlock.RUN_SCRIPT, autoBlock(true, null, "own"))
        assertEquals(AutoBlock.ANDROID_ASKS, autoBlock(true, null, "own", androidAsks = true))
        assertEquals(AutoBlock.OTHER_INSTALLER, autoBlock(true, "com.android.vending", "own"))
    }
}
