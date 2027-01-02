package io.github.theprismsystem.savehalla.helper

import android.net.LocalSocket
import android.net.LocalSocketAddress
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
import io.github.theprismsystem.savehalla.core.share.SaveFamilies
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
import java.io.FilterInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertContentEquals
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
            val socket = LocalSocket()
            socket.connect(
                LocalSocketAddress(HelperNames.socket(context.packageName), LocalSocketAddress.Namespace.ABSTRACT),
            )
            session =
                HelperSession(Counted(socket.inputStream), socket.outputStream, scope) {
                    runCatching { socket.shutdownInput() }
                    runCatching { socket.shutdownOutput() }
                    socket.close()
                }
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

    /** How many bytes the helper sent, of files and of answers. */
    private val sent = AtomicLong()

    private inner class Counted(
        input: InputStream,
    ) : FilterInputStream(input) {
        override fun read() = super.read().also { if (it >= 0) sent.incrementAndGet() }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ) = super.read(buffer, offset, length).also { if (it > 0) sent.addAndGet(it.toLong()) }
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
        comeAndGo()
        assertEquals(DRIVE, drive.length())
        assertTrue(sent.get() < MOST_READ, "It read ${sent.get()} bytes")
    }

    /** The form that X1 BOX makes a new drive in. It grows as the saves come. */
    @Test
    fun savesComeAndGoOnADriveThatGrows() {
        folder.mkdirs()
        Qcow2Drive.write(drive, DRIVE, blank())
        val small = drive.length()
        comeAndGo()
        assertTrue(drive.length() > small, "The image didn't grow")
    }

    /** Nothing says that an image ends with a whole cluster. */
    @Test
    fun aDriveThatEndsInTheMiddleOfAClusterGrowsToo() {
        folder.mkdirs()
        Qcow2Drive.write(drive, DRIVE, blank(), cutEnd = true)
        comeAndGo()
    }

    private fun comeAndGo() {
        val collector = SaveTools.collector(session)
        val restorer = SaveTools.restorer(session)
        val out = File(folder, "out.zip")
        val restore = { game: GameIdentity, unit: File ->
            assertIs<RestoreResult.Restored>(restorer.restore(RestoreRequest(request(game), true), unit)).state
        }
        val hash = { game: GameIdentity ->
            assertIs<CollectResult.Collected>(collector.collect(request(game), out)).contentHash
        }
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
            FolderUnit.read(first, DefinitionLoader.packed.getValue("hakux").of(halo), FolderUnit::contentHash),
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
    }

    /** hakuX keeps the same saves as plain folders. The two are one of the SaveFamilies. */
    @Test
    fun aSaveGoesFromHakuxToTheDriveAndBack() {
        folder.mkdirs()
        emptyDrive()
        val collector = SaveTools.collector(session)
        val restorer = SaveTools.restorer(session)
        assertEquals(setOf("hakux", XboxDriveImage.LAYOUT), SaveFamilies.layoutsWith("hakux", "xbox"))
        val inFolders = { name: String ->
            val root = File(folder, name).apply { mkdirs() }
            val files =
                root
                    .walk()
                    .filter(File::isFile)
                    .map { it.relativeTo(root).path }
                    .toList()
            CollectRequest(halo, "hakux", "", root.path, files, emptyMap(), null, null)
        }
        val played = File(folder, "played/UDATA/${halo.saveId.lowercase()}/0001/save.bin")
        played.apply { parentFile?.mkdirs() }.writeBytes(ByteArray(200_000) { 7 })
        val move = { from: CollectRequest, to: CollectRequest ->
            val unit = File(folder, "move.zip")
            val taken = assertIs<CollectResult.Collected>(collector.collect(from, unit))
            assertIs<RestoreResult.Restored>(restorer.restore(RestoreRequest(to, true, taken.artifact), unit))
            taken.contentHash
        }
        restorer.restore(RestoreRequest(request(other), true), unit(other, 2))
        val first = move(inFolders("played"), request(halo))
        assertEquals(first, move(request(halo), inFolders("back")))
        val back = File(folder, "back").walk().filter(File::isFile).single { it.name == "save.bin" }
        assertContentEquals(played.readBytes(), back.readBytes())
        val left = assertIs<CollectResult.Collected>(collector.collect(request(other), File(folder, "left.zip")))
        val packed = DefinitionLoader.packed.getValue("hakux").of(other)
        assertEquals(FolderUnit.read(unit(other, 2), packed, FolderUnit::contentHash), left.contentHash)
    }

    /** A drive of 8 GB with nothing on E:, which takes only the space of what is written. */
    private fun emptyDrive() =
        RandomAccessFile(drive, "rw").use { drive ->
            drive.setLength(DRIVE)
            blank().forEach { (at, bytes) ->
                drive.seek(at)
                drive.write(bytes)
            }
        }

    /** What a formatted E: without files has, by where it is on the drive. */
    private fun blank(): Map<Long, ByteArray> {
        val table = (E_SIZE / CLUSTER + 1) * 4
        return mapOf(
            E to "FATX".toByteArray() + byteArrayOf(1, 2, 3, 4, 32, 0, 0, 0, 1, 0, 0, 0),
            E + PAGE to byteArrayOf(-8, -1, -1, -1, -1, -1, -1, -1),
            E + PAGE + (table + PAGE - 1) / PAGE * PAGE to ByteArray(CLUSTER.toInt()) { -1 },
        )
    }

    private companion object {
        const val TIME = 1_766_000_000_000

        /** Far less than the drive, and more than what the steps read of it. */
        const val MOST_READ = 256L * 1024 * 1024
        const val DRIVE = 0x1DD156000L
        const val E = 0xABE80000L
        const val E_SIZE = 0x1312D6000L
        const val PAGE = 4096L
        const val CLUSTER = 16384L
    }
}
