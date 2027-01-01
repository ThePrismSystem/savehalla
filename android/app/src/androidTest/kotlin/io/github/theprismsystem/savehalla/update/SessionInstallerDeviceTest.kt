package io.github.theprismsystem.savehalla.update

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.update.InstallResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class SessionInstallerDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Android looks at the file first, so this ends without a question and without a session left open. */
    @Test
    fun aFileThatAndroidRefusesFailsAndLeavesNoSession() {
        val sessions = { context.packageManager.packageInstaller.mySessions.size }
        val before = sessions()
        val apk = File(context.cacheDir, "refused.apk").apply { writeText("no apk") }
        try {
            val result =
                runBlocking { withTimeout(TIMEOUT_MS) { SessionInstaller(context).install(apk, mayAsk = false) } }
            assertEquals(InstallResult.FAILED, result)
            assertEquals(before, sessions())
        } finally {
            apk.delete()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 30_000L
    }
}
