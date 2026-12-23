package io.github.theprismsystem.savehalla.work

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** scripts/device-test.sh sends the helper's EMULATOR_CLOSED broadcast as root before these tests run. */
@RunWith(AndroidJUnit4::class)
class WakeDeviceTest {
    @Test
    fun closedBroadcastQueuesOneUploadForThePackage() {
        val pkg = InstrumentationRegistry.getArguments().getString("wakePackage")
        assumeTrue("run through scripts/device-test.sh", pkg != null)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val work = WorkManager.getInstance(context).getWorkInfosByTag(SyncEmulatorWorker.tag(checkNotNull(pkg))).get()
        assertEquals(1, work.size)
        assertEquals(
            pkg,
            work
                .single()
                .tags
                .first { it.startsWith("sync:") }
                .removePrefix("sync:"),
        )
    }
}
