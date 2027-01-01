package io.github.theprismsystem.savehalla.helper

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.files.RootFileAccess
import io.github.theprismsystem.savehalla.sigil.SigilSaveCollector
import io.github.theprismsystem.savehalla.sigil.SigilSaveRestorer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import kotlin.test.assertIs

@RunWith(AndroidJUnit4::class)
class XboxDriveDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var session: HelperSession

    @Before
    fun connect() =
        runBlocking {
            session = requireNotNull(HelperClient(context).connect(scope)) { "No helper; run scripts/device-test.sh" }
            val (hello, _) =
                session.call {
                    Hello(
                        it,
                        HelperProtocol.VERSION,
                        1,
                        listOf(context.packageName),
                    )
                }
            assertIs<HelloOk>(hello)
            Unit
        }

    @After
    fun close() {
        session.close()
        scope.cancel()
    }

    @Test
    fun measure() {
        val drive = File(context.filesDir, "x1/hdd.img")
        drive.parentFile?.mkdirs()
        emptyDrive(drive)
        val game = GameIdentity("xbox", "MS-100", "4D530064", "MS-100", 0)
        val request =
            CollectRequest(
                game,
                "x1box",
                "",
                checkNotNull(drive.parent),
                listOf("hdd.img"),
                mapOf("hdd_path" to drive.path),
                null,
                null,
            )
        val unit = File(context.cacheDir, "x1.zip")
        FolderUnit.write(
            listOf("UDATA/4d530064/TitleMeta.xbx", "UDATA/4d530064/0001/big.bin").map {
                FolderUnit.Entry(it, ByteArray(if ("big" in it) 4_000_000 else 20) { 7 }, 1_766_000_000_000)
            },
            unit,
        )
        val access = RootFileAccess(session)
        val collector = SigilSaveCollector { access }
        val none = timed("collect of an empty drive") { collector.collect(request, File(context.cacheDir, "x1-none")) }
        Log.i("X1", "$none")
        assertIs<RestoreResult.Restored>(
            timed("restore") { SigilSaveRestorer { access }.restore(RestoreRequest(request, true), unit) },
        )
        val out = File(context.cacheDir, "x1-out.zip")
        val got = timed("collect") { collector.collect(request, out) }
        Log.i("X1", "${(got as? CollectResult.Collected)?.contentHash} ${out.length()} drive ${drive.length()}")
        drive.parentFile?.deleteRecursively()
    }

    private fun <T> timed(
        name: String,
        run: () -> T,
    ): T {
        val start = System.nanoTime()
        return run().also { Log.i("X1", "$name took ${(System.nanoTime() - start) / 1_000_000} ms") }
    }

    /** A drive of 8 GB with nothing on E:, which takes only the space of what is written. */
    private fun emptyDrive(file: File) =
        RandomAccessFile(file, "rw").use { drive ->
            drive.setLength(DRIVE)
            drive.seek(E)
            drive.write("FATX".toByteArray())
            drive.write(byteArrayOf(1, 2, 3, 4, 32, 0, 0, 0, 1, 0, 0, 0))
            drive.seek(E + PAGE)
            drive.write(byteArrayOf(-8, -1, -1, -1, -1, -1, -1, -1))
            val clusters = (E_SIZE / CLUSTER + 1) * 4
            drive.seek(E + PAGE + (clusters + PAGE - 1) / PAGE * PAGE)
            drive.write(ByteArray(CLUSTER.toInt()) { -1 })
        }

    private companion object {
        const val DRIVE = 0x1DD156000L
        const val E = 0xABE80000L
        const val E_SIZE = 0x1312D6000L
        const val PAGE = 4096L
        const val CLUSTER = 16384L
    }
}
