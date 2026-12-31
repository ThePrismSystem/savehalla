package io.github.theprismsystem.savehalla.update

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class ApkFilesDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun anApkFileTellsWhatAndroidKnowsOnceItIsInstalled() {
        val installed = ApkFiles.installed(context)
        assertEquals(1, installed.certificates.size)
        assertEquals(installed, ApkFiles.read(context, File(context.applicationInfo.sourceDir)))
    }

    @Test
    fun anotherFileIsNoApk() {
        val file = File(context.cacheDir, "no.apk").apply { writeText("no apk") }
        assertNull(ApkFiles.read(context, file))
        assertTrue(file.delete())
    }
}
