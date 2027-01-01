package io.github.theprismsystem.savehalla.helper

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.drive.DriveSaves
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.sigil.SaveTools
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
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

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
        folder.deleteRecursively()
        scope.cancel()
    }

    private val folder = File(context.filesDir, "x1")
    private val drive = File(folder, XboxDriveImage.FILE)
    private val halo = GameIdentity("xbox", "MS-100", "4D530064", "MS-100", 0)
    private val other = GameIdentity("xbox", "MS-004", "4D530004", "MS-004", 0)

    private fun request(
        game: GameIdentity,
        state: ByteArray? = null,
    ) = CollectRequest(
        game,
        XboxDriveImage.LAYOUT,
        "",
        folder.path,
        listOf(XboxDriveImage.FILE),
        emptyMap(),
        null,
        state,
    )

    /** A save of [game] as hakuX gives it, with [size] bytes of [fill]. */
    private fun unit(
        game: GameIdentity,
        fill: Byte,
        size: Int = 200_000,
    ): File {
        val save = "UDATA/${game.saveId.lowercase()}"
        val entries = mapOf("$save/TitleMeta.xbx" to 20, "$save/0001/save.bin" to size)
        return File(folder, "${game.saveId}-$fill.zip").also { file ->
            FolderUnit.write(
                entries.map { (path, length) -> FolderUnit.Entry(path, ByteArray(length) { fill }, TIME) },
                file,
            )
        }
    }

    /** Backs up, restores and puts back on a drive of 8 GB, as large as the real one. No step may read all of it. */
    @Test
    fun savesOnTheDriveComeAndGoWithoutTheRestOfIt() {
        folder.mkdirs()
        emptyDrive()
        val collector = SaveTools.collector(session)
        val restorer = SaveTools.restorer(session)
        val out = File(folder, "out.zip")
        val restore = { game: GameIdentity, unit: File ->
            assertIs<RestoreResult.Restored>(restorer.restore(RestoreRequest(request(game), true), unit)).state
        }
        val hash = { game: GameIdentity ->
            assertIs<CollectResult.Collected>(collector.collect(request(game), out)).contentHash
        }
        val start = System.nanoTime()

        assertIs<CollectResult.NoSaves>(collector.collect(request(halo), out))
        assertEquals(emptyList(), collector.cardIds(XboxDriveImage.LAYOUT, folder.path, drive.path))

        val first = unit(halo, 1)
        val state = restore(halo, first)
        restore(other, unit(other, 2))
        assertEquals(
            listOf("4D530004", "4D530064"),
            collector.cardIds(XboxDriveImage.LAYOUT, folder.path, drive.path),
        )
        // The same hash as hakuX's folders give, so the two apps can share a save.
        assertEquals(
            FolderUnit.contentHash(FolderUnit.read(first, DefinitionLoader.packed.getValue("hakux").of(halo))),
            hash(halo),
        )
        val again = assertIs<CollectResult.Collected>(collector.collect(request(halo, state), out))
        assertEquals(SaveChange.UNCHANGED, again.change)

        // A safety copy goes back over a larger save, and the other game's stays as it is.
        val others = hash(other)
        // All that a put-back knows of a game that left the library is its ID.
        val known = GameIdentity("xbox", halo.saveId, halo.saveId, halo.saveId, 0)
        val access = DriveSaves(collector, restorer).over(HelperRootAccess(session), folder.path, known)
        val kept = File(folder, "kept")
        runBlocking { access.copy(drive.path, kept) }
        restore(halo, unit(halo, 3, size = 900_000))
        runBlocking { access.write(drive.path, kept) }
        assertEquals(again.contentHash, runBlocking { access.sha256(drive.path) })
        assertEquals(others, hash(other))
        assertEquals(DRIVE, drive.length())

        val seconds = (System.nanoTime() - start) / 1_000_000_000
        assertTrue(seconds < LONGEST_SECONDS, "It took $seconds seconds")
    }

    /** A drive of 8 GB with nothing on E:, which takes only the space of what is written. */
    private fun emptyDrive() =
        RandomAccessFile(drive, "rw").use { drive ->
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
        const val TIME = 1_766_000_000_000

        /** To copy or hash the drive once takes longer. */
        const val LONGEST_SECONDS = 15
        const val DRIVE = 0x1DD156000L
        const val E = 0xABE80000L
        const val E_SIZE = 0x1312D6000L
        const val PAGE = 4096L
        const val CLUSTER = 16384L
    }
}
