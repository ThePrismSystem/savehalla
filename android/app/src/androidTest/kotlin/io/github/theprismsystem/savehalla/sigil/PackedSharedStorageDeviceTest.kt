package io.github.theprismsystem.savehalla.sigil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.helper.HelperClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Saves that SaveHalla packs itself, in shared storage. The helper refuses that, so the app reads and writes them. */
@RunWith(AndroidJUnit4::class)
class PackedSharedStorageDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root = File("/storage/emulated/0/Documents/savehalla-packed-test")

    @After
    fun cleanUp() {
        root.deleteRecursively()
        scope.cancel()
    }

    @Test
    fun aSaveInSharedStorageComesAndGoesWithItsTime() =
        runBlocking {
            val session =
                requireNotNull(HelperClient(context).connect(scope)) { "No helper; run scripts/device-test.sh" }
            assertIs<HelloOk>(
                session.call { Hello(it, HelperProtocol.VERSION, 1, listOf(context.packageName)) }.first,
            )
            val game = GameIdentity("xbox", "MS-100", "4D530064", "MS-100", 0)
            val path = "UDATA/4d530064/TitleMeta.xbx"
            val save = File(root, path)
            save.parentFile?.mkdirs()
            save.writeText("old")
            save.setLastModified(TIME)
            val request = CollectRequest(game, "hakux", "", root.path, listOf(path), emptyMap(), null, null)
            val unit = File(context.cacheDir, "packed-test.zip")
            try {
                assertIs<CollectResult.Collected>(SaveTools.collector(session).collect(request, unit))
                save.writeText("played on")
                val restored = SaveTools.restorer(session).restore(RestoreRequest(request, true), unit)
                assertIs<RestoreResult.Restored>(restored)
            } finally {
                unit.delete()
                session.close()
            }
            assertEquals("old", save.readText())
            assertEquals(TIME, save.lastModified())
        }

    private companion object {
        const val TIME = 1_766_000_000_000
    }
}
