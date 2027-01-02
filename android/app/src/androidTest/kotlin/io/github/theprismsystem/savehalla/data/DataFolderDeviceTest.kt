package io.github.theprismsystem.savehalla.data

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.data.DataChoice
import io.github.theprismsystem.savehalla.core.data.DataFolder
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.AgeNotes
import io.github.theprismsystem.savehalla.core.sync.CopyAges
import io.github.theprismsystem.savehalla.core.sync.CopyTrust
import io.github.theprismsystem.savehalla.core.sync.SafetyCopies
import io.github.theprismsystem.savehalla.core.sync.SharedCopies
import io.github.theprismsystem.savehalla.core.sync.Uptime
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** The player's folder on Android's shared storage, which isn't the file system the unit tests run on. */
@RunWith(AndroidJUnit4::class)
class DataFolderDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val name = "data-folder-${UUID.randomUUID()}"
    private val privateDir = File(app.cacheDir, name)
    private val picked = File("/storage/emulated/0/$name")
    private var now = System.currentTimeMillis()

    private val choice = JsonFileStore(File(privateDir, "choice.json"), DataChoice.serializer()) { DataChoice() }
    private val trust = JsonFileStore(File(privateDir, "trust.json"), CopyTrust.serializer()) { CopyTrust() }
    private val settings = JsonFileStore(File(privateDir, "settings.json"), Settings.serializer()) { Settings() }
    private val copies: SafetyCopies =
        SafetyCopies(
            File(privateDir, DataFolder.SAFETY),
            { now },
            CopyAges(
                JsonFileStore(File(privateDir, "ages.json"), AgeNotes.serializer()) { AgeNotes() },
            ) { Uptime(1, 0) },
            SharedCopies({ data.current?.let { File(it, DataFolder.SAFETY) } }, trust),
        )
    private val data: DataFolder = DataFolder(privateDir, choice, copies)

    @Before
    fun allowFiles() {
        ParcelFileDescriptor
            .AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand(
                    "appops set ${app.packageName} MANAGE_EXTERNAL_STORAGE allow",
                ),
            ).use { it.readBytes() }
        assertTrue(privateDir.mkdirs())
        assertTrue(picked.mkdirs())
    }

    @After
    fun cleanUp() {
        privateDir.deleteRecursively()
        picked.deleteRecursively()
    }

    @Test
    fun aBackupGoesToSharedStorageAndBack() {
        settings.write(Settings(deviceName = "Thor"))
        val save = File(privateDir, "saves/GC/save.gci").apply { parentFile?.mkdirs() }
        save.writeText("old")
        val root = File(privateDir, "saves").path
        val kept =
            runBlocking { copies.keep(GAME, root, listOf("GC/save.gci")) { from, into -> File(from).copyTo(into) } }
        assertNotNull(kept)

        data.use(picked)
        assertTrue(data.moveBackups { emptySet() })
        now += 2 * SafetyCopies.SETTLED_MS
        assertFalse(data.moveBackups { emptySet() })
        val shared = copies.of(GAME).single()
        assertTrue(shared.shared)
        assertTrue(shared.trusted)
        assertEquals("old", File(shared.folder, "GC/save.gci").readText())
        assertEquals("Thor", data.find(picked)?.deviceName)

        data.use(null)
        val back = copies.of(GAME).single()
        assertFalse(back.shared)
        assertTrue(back.trusted)
        assertEquals("old", File(back.folder, "GC/save.gci").readText())
        assertNull(data.current)
        assertEquals(emptyList<String>(), picked.list().orEmpty().toList())
    }

    private companion object {
        const val GAME = "/storage/emulated/0/game.iso"
    }
}
