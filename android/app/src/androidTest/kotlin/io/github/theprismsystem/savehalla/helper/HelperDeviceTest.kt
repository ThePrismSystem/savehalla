package io.github.theprismsystem.savehalla.helper

import android.os.Environment
import android.os.ParcelFileDescriptor
import android.system.Os
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.helper.Entries
import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.Failure
import io.github.theprismsystem.savehalla.core.helper.FailureCode
import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.helper.Grants
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperJson
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperRequest
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.ListDir
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.helper.Read
import io.github.theprismsystem.savehalla.core.helper.ReadGrants
import io.github.theprismsystem.savehalla.core.helper.ReadText
import io.github.theprismsystem.savehalla.core.helper.RemoveFile
import io.github.theprismsystem.savehalla.core.helper.Text
import io.github.theprismsystem.savehalla.core.helper.Walk
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.core.helper.WriteFile
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.files.RootFileAccess
import io.github.theprismsystem.savehalla.packed.FolderCollector
import io.github.theprismsystem.savehalla.packed.FolderRestorer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Needs the helper running as root. scripts/device-test.sh starts it before these tests. */
@RunWith(AndroidJUnit4::class)
class HelperDeviceTest {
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
                        listOf(context.packageName, FAKE),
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
    fun helloAnswers() =
        runBlocking {
            val (hello, _) = session.call { Hello(it, HelperProtocol.VERSION, 1, listOf(context.packageName)) }
            assertEquals("external", assertIs<HelloOk>(hello).starter)
        }

    @Test
    fun saysWhichFoldersAnAppMayOpen() =
        runBlocking {
            // The stand-in was never given a folder, nor access to all files.
            val grants = session.call { ReadGrants(it, FAKE) }.first
            assertEquals(Grants(grants.id, emptyList(), allFiles = false), grants)
            // This app asks for all files, and scripts/device-test.sh or an earlier test may have given it.
            val own = assertIs<Grants>(session.call { ReadGrants(it, context.packageName) }.first)
            assertEquals(Environment.isExternalStorageManager(), own.allFiles)
        }

    @Test
    fun otherAppsAreDisconnected() =
        runBlocking {
            val knock = "/data/data/$FAKE/files/knock.txt"
            session.call { RemoveFile(it, knock) }
            // A Hello the helper would answer if it talked to the fake emulator at all.
            val hello = Hello(1, HelperProtocol.VERSION, 1, listOf(FAKE))
            val header = HelperJson.json.encodeToString(HelperRequest.serializer(), hello).encodeToByteArray()
            val frame = ByteArrayOutputStream().also { FrameCodec.write(it, header) }.toByteArray()
            val socket = HelperNames.socket(context.packageName)
            shell(
                "am start -n $FAKE/.KnockActivity --es socket $socket --es frame ${Base64.encodeToString(
                    frame,
                    Base64.NO_WRAP,
                )}",
            )
            val answer =
                withTimeout(KNOCK_WAIT_MS) {
                    var text: String? = null
                    while (text == null) {
                        text = (session.call { ReadText(it, knock) }.first as? Text)?.text
                        if (text == null) delay(POLL_MS)
                    }
                    text
                }
            assertEquals("closed", answer)
        }

    @Test
    fun helloNamingAnAppWithoutADefinitionIsRefused() =
        runBlocking {
            val (hello, _) = session.call { Hello(it, HelperProtocol.VERSION, 1, listOf("com.android.settings")) }
            assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(hello).code)
        }

    @Test
    fun walksAppOwnAndroidData() =
        runBlocking {
            val files = requireNotNull(context.getExternalFilesDir(null))
            File(files, "walk/inner").mkdirs()
            File(files, "walk/inner/save.bin").writeBytes(byteArrayOf(1, 2, 3))
            val (response, _) = session.call { Walk(it, File(files, "walk").path, 12) }
            val entries = assertIs<Entries>(response).entries
            assertTrue(entries.any { it.path == "inner/save.bin" && it.size == 3L }, entries.toString())
        }

    @Test
    fun walksAFolderOfManySaves() =
        runBlocking {
            val saves = File(requireNotNull(context.getExternalFilesDir(null)), "many/SAVEDATA")
            saves.deleteRecursively()
            saves.mkdirs()
            repeat(MANY) { File(saves, "ULUS%05d_GAME_DATA_SLOT.BIN".format(it)).createNewFile() }
            val (response, _) = withTimeout(TIMEOUT_MS) { session.call { Walk(it, saves.path, 12) } }
            assertEquals(MANY, assertIs<Entries>(response).entries.size)
            saves.deleteRecursively()
            Unit
        }

    @Test
    fun writtenFileTakesItsFoldersOwnerAndLabel() =
        runBlocking {
            val files = requireNotNull(context.getExternalFilesDir(null))
            val folder = File(files, "written").also { it.deleteRecursively() }
            val target = File(folder, "new/save.bin")
            assertIs<Ok>(session.call(byteArrayOf(4, 5, 6)) { WriteFile(it, target.path, 0, true) }.first)
            assertContentEquals(byteArrayOf(4, 5, 6), target.readBytes())
            assertEquals(Os.stat(files.path).st_uid, Os.stat(target.path).st_uid)
            assertContentEquals(Os.getxattr(files.path, LABEL), Os.getxattr(target.path, LABEL))
            assertIs<Ok>(session.call(byteArrayOf(7)) { WriteFile(it, target.path, 0, true) }.first)
            assertContentEquals(byteArrayOf(7), target.readBytes())
            assertIs<Ok>(session.call { RemoveFile(it, target.path) }.first)
            assertEquals(false, target.exists())
            folder.deleteRecursively()
            Unit
        }

    @Test
    fun aSavesEmptyFolderIsMadeInAnotherAppsFolder() =
        runBlocking {
            val files = "/data/data/$FAKE/files"
            val folder = "round-trip-${System.nanoTime()}"
            val access = RootFileAccess(session)
            assertTrue(access.makeFolder(files, "$folder/empty"))
            assertEquals(listOf("empty" to true), access.list(files, folder)?.map { it.name to it.isDirectory })
            // The emulator couldn't write to a folder root owned.
            val like = shell("stat -c %u:%g $files").trim()
            assertEquals(like, shell("stat -c %u:%g $files/$folder/empty").trim())
            shell("rm -r $files/$folder")
            Unit
        }

    @Test
    fun anXboxDriveKeepsItsTimesThroughTheHelper() =
        runBlocking {
            val drive = File(context.filesDir, "hakux/Partition1").also { it.deleteRecursively() }
            val meta = File(drive, "UDATA/4d530064/TitleMeta.xbx")
            meta.parentFile?.mkdirs()
            meta.writeText("meta")
            meta.setLastModified(XBOX_TIME)
            val access = RootFileAccess(session)
            val game = GameIdentity("xbox", "4D530064", "4D530064", "4D530064", 0)
            val listing = listOf("UDATA/4d530064/TitleMeta.xbx")
            val saves = DefinitionLoader.packed.getValue("hakux")
            val request = CollectRequest(game, "hakux", "", drive.path, listing, emptyMap(), null, null)
            val unit = File(context.cacheDir, "hakux-unit.zip")
            val collected = assertIs<CollectResult.Collected>(FolderCollector(saves) { access }.collect(request, unit))
            meta.delete()

            val restored =
                FolderRestorer(
                    saves,
                ) { access }.restore(RestoreRequest(request.copy(state = collected.state), true), unit)

            assertIs<RestoreResult.Restored>(restored)
            assertEquals("meta", meta.readText())
            assertEquals(XBOX_TIME, meta.lastModified())
            drive.parentFile?.deleteRecursively()
            unit.delete()
            Unit
        }

    @Test
    fun linkAtThePartsNameIsReplacedNotFollowed() =
        runBlocking {
            val folder = File(context.filesDir, "linked").also { it.deleteRecursively() }
            val elsewhere = File(context.filesDir, "elsewhere.bin").also { it.writeBytes(byteArrayOf(1)) }
            val target = File(folder.also { it.mkdirs() }, "save.bin")
            Os.symlink(elsewhere.path, target.path + ".savehalla-part")
            assertIs<Ok>(session.call(byteArrayOf(4, 5, 6)) { WriteFile(it, target.path, 0, true) }.first)
            assertContentEquals(byteArrayOf(1), elsewhere.readBytes())
            assertContentEquals(byteArrayOf(4, 5, 6), target.readBytes())
            assertEquals(Os.stat(folder.path).st_uid, Os.lstat(target.path).st_uid)
            folder.deleteRecursively()
            elsewhere.delete()
            Unit
        }

    @Test
    fun listingWithADanglingLinkKeepsTheHelperUp() =
        runBlocking {
            val folder = File(context.filesDir, "dangling").also { it.deleteRecursively() }
            File(folder.also { it.mkdirs() }, "save.bin").writeBytes(byteArrayOf(1))
            Os.symlink(File(context.filesDir, "removed").path, File(folder, "gone.bin").path)
            val (listed, _) = session.call { ListDir(it, folder.path) }
            assertEquals(listOf("save.bin"), assertIs<Entries>(listed).entries.map { it.path })
            val (hello, _) = session.call { Hello(it, HelperProtocol.VERSION, 1, listOf(context.packageName)) }
            assertIs<HelloOk>(hello)
            folder.deleteRecursively()
            Unit
        }

    @Test
    fun refusesPathOfUnwatchedPackage() =
        runBlocking {
            val (response, _) = session.call { Read(it, "/data/data/com.android.providers.settings/databases/x", 0, 1) }
            assertEquals(FailureCode.REJECTED_PATH, assertIs<Failure>(response).code)
        }

    @Test
    fun reportsStartAndDeathOfWatchedPackage() =
        runBlocking {
            shell("am force-stop $FAKE")
            withTimeout(TIMEOUT_MS) {
                val launched = CompletableDeferred<Int>()
                val started =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        session.events.first { it.type == EventType.STARTED && it.pid == launched.await() }
                    }
                assertIs<Ok>(session.call { Watch(it, listOf(FAKE)) }.first)
                val pid = launchFake().also(launched::complete)
                started.await()
                val died =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        session.events.first { it.type == EventType.DIED && it.pid == pid }
                    }
                shell("am force-stop $FAKE")
                assertEquals(FAKE, died.await().pkg)
            }
        }

    @Test
    fun clientThatStartsWatchingLateLearnsWhatIsRunning() =
        runBlocking {
            shell("am force-stop $FAKE")
            withTimeout(TIMEOUT_MS) {
                val launched = CompletableDeferred<Int>()
                val started =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        session.events.first { it.type == EventType.STARTED && it.pid == launched.await() }
                    }
                assertIs<Ok>(session.call { Watch(it, listOf(FAKE)) }.first)
                val pid = launchFake().also(launched::complete)
                started.await()
                val late = requireNotNull(HelperClient(context).connect(scope))
                try {
                    late.call { Hello(it, HelperProtocol.VERSION, 1, listOf(context.packageName)) }
                    val replayed =
                        async(start = CoroutineStart.UNDISPATCHED) {
                            late.events.first { it.pkg == FAKE && it.type == EventType.STARTED && it.pid == pid }
                        }
                    assertIs<Ok>(late.call { Watch(it, listOf(FAKE)) }.first)
                    replayed.await()
                } finally {
                    late.close()
                    shell("am force-stop $FAKE")
                }
            }
            Unit
        }

    /** Starts the fake emulator and gives its process ID. One that was just stopped can still be around, dying. */
    private fun launchFake(): Int {
        val before = pidsOfFake()
        shell("am start -W -n $FAKE/.WriteSavesActivity")
        return (pidsOfFake() - before).single()
    }

    private fun pidsOfFake(): Set<Int> =
        shell("pidof $FAKE")
            .trim()
            .split(' ')
            .mapNotNull { it.toIntOrNull() }
            .toSet()

    private fun shell(command: String): String {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }.decodeToString()
    }

    private companion object {
        const val KNOCK_WAIT_MS = 20_000L
        const val POLL_MS = 200L

        /** The fake emulator: the helper serves only packages SaveHalla has a definition for. */
        const val FAKE = "io.github.theprismsystem.savehalla.fakeemulator"
        const val LABEL = "security.selinux"
        const val TIMEOUT_MS = 30_000L
        const val MANY = 2_000
        const val XBOX_TIME = 1_766_000_000_000L

        init {
            check(BuildConfig.DEBUG) { "Device tests run against the debug build" }
        }
    }
}
