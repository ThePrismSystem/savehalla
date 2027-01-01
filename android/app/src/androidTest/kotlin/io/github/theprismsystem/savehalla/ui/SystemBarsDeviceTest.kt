package io.github.theprismsystem.savehalla.ui

import android.content.res.Configuration
import android.os.ParcelFileDescriptor
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.MainActivity
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** SaveHalla's screens are dark, so the clock and icons over them have to be light. */
@RunWith(AndroidJUnit4::class)
class SystemBarsDeviceTest {
    private val before = shell("cmd uimode night").substringAfter(": ").trim()

    private fun shell(command: String): String {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        return ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use {
            it.readBytes().decodeToString()
        }
    }

    @After
    fun cleanUp() {
        shell("cmd uimode night $before")
    }

    @Test
    fun iconsAreLightInAndroidsLightTheme() {
        shell("cmd uimode night no")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                val night = it.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                assertEquals(Configuration.UI_MODE_NIGHT_NO, night)
                val bars = WindowCompat.getInsetsController(it.window, it.window.decorView)
                assertFalse(bars.isAppearanceLightStatusBars)
                assertFalse(bars.isAppearanceLightNavigationBars)
            }
        }
    }
}
