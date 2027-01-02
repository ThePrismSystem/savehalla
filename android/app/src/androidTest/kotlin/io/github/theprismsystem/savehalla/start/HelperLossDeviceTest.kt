package io.github.theprismsystem.savehalla.start

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.AgeNotes
import io.github.theprismsystem.savehalla.core.sync.CopyAges
import io.github.theprismsystem.savehalla.core.sync.PullEnvironment
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.core.sync.PullPass
import io.github.theprismsystem.savehalla.core.sync.PullRunner
import io.github.theprismsystem.savehalla.core.sync.PutBacks
import io.github.theprismsystem.savehalla.core.sync.SafetyCopies
import io.github.theprismsystem.savehalla.core.sync.SaveFiles
import io.github.theprismsystem.savehalla.core.sync.Uptime
import io.github.theprismsystem.savehalla.files.RootFileAccess
import io.github.theprismsystem.savehalla.files.TimedFileAccess
import io.github.theprismsystem.savehalla.helper.HelperRootAccess
import io.github.theprismsystem.savehalla.packed.FolderRestorer
import io.github.theprismsystem.savehalla.shell
import io.github.theprismsystem.savehalla.work.SyncGraph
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
import java.io.InputStream
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** The helper is killed between two files of a restore. The save from before it is back after the next start. */
@RunWith(AndroidJUnit4::class)
class HelperLossDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val helper = HelperProcess(instrumentation)
    private val dir = File(context.cacheDir, "helper-loss")

    // Not the test's own, which would wait for a session a failed check left open.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val records by lazy {
        JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    }
    private val definition = DefinitionLoader.loadAll().single { it.id == "hakux" }
    private val identity = GameIdentity("xbox", SAVE_ID, SAVE_ID, SAVE_ID, 0)
    private val target = GameTarget(LocalGame(GAME, 1, 1, "xbox", identity, null), 1, GAME)

    @Before
    fun setUp() {
        dir.deleteRecursively()
        dir.mkdirs()
    }

    @After
    fun cleanUp() {
        scope.cancel()
        helper.startFile.parentFile?.deleteRecursively()
        shell("su 0 rm -rf $ROOT")
        dir.deleteRecursively()
    }

    @Test
    fun aRestoreTheHelperDiesInIsUndoneOnTheNextRun() =
        runBlocking<Unit> {
            val launcher = SyncGraph.get(context).launcher(scope, FAKE)
            helper.stop()
            helper.startFromTheStartFile(launcher)
            val first = assertNotNull(launcher.attach()).session
            FILES.forEach { HelperRootAccess(first).write("$ROOT/$it", text("old")) }

            val pull = runner(first).pullSave(pass(first), target, save(), SaveFiles(FILES), overwriteLocal = true)
            assertEquals(PullOutcome.Incomplete, pull)
            assertEquals(setOf(GameKey(FAKE, GAME)), records.read().pendingPutBacks.keys)
            first.close()

            helper.startFromTheStartFile(launcher)
            val second = assertNotNull(launcher.attach()).session
            val access = HelperRootAccess(second)
            // One file was replaced before the helper died, so the save was half restored.
            assertEquals(setOf("new", "old"), FILES.map { access.readText("$ROOT/$it") }.toSet())
            // Without a helper, nothing could note what the restore left. The player may have saved since,
            // so the files are kept in a safety copy and the player hears of it.
            assertEquals(
                PutBacks.Done(replaced = listOf(GAME)),
                runner(second).putBacks.pending(FAKE, access),
            )
            assertEquals(listOf("old", "old"), FILES.map { access.readText("$ROOT/$it") })
            assertEquals(emptyMap(), records.read().pendingPutBacks)
            second.close()
        }

    private fun pass(session: HelperSession) =
        PullPass(EmulatorRun(FAKE, definition, ROOT, FILES, emptyMap()), HelperRootAccess(session)) { true }

    private val ages by lazy {
        CopyAges(JsonFileStore(File(dir, "ages.json"), AgeNotes.serializer()) { AgeNotes() }) { Uptime(1, 0) }
    }

    private fun runner(session: HelperSession) =
        PullRunner(
            Romm(),
            FolderRestorer(checkNotNull(definition.packed)) { DiesAfterOneFile(RootFileAccess(session)) },
            records,
            { Settings(serverUrl = "https://romm.example", deviceId = "dev-1") },
            PullEnvironment(SafetyCopies(File(dir, "safety"), { NOW }, ages), { NOW }, File(dir, "temp")),
        )

    private inner class DiesAfterOneFile(
        private val access: TimedFileAccess,
    ) : TimedFileAccess by access {
        override fun write(
            root: String,
            path: String,
            content: InputStream,
            mtimeMs: Long,
        ) = access.write(root, path, content, mtimeMs).also { helper.kill() }
    }

    /** RomM with one save, both files of it newer. */
    private inner class Romm : SaveSource {
        override suspend fun saves(
            romIds: List<Int>,
            slot: String,
            deviceId: String,
        ) = emptyList<RommSave>()

        override suspend fun states(romIds: List<Int>) = emptyList<RommState>()

        override suspend fun downloadSave(
            id: Int,
            deviceId: String,
            into: File,
        ) = unit().copyTo(into, overwrite = true).let {}

        override suspend fun downloadState(
            id: Int,
            into: File,
        ) = error("not used")
    }

    private fun unit() =
        File(dir, "unit.zip").also { zip ->
            FolderUnit.write(FILES.map { FolderUnit.Entry(it, "new".encodeToByteArray(), NOW) }, zip)
        }

    private fun save() = RommSave(1, "save.zip", "autosave", "now", "hash", 1, "hakux", null)

    private fun text(text: String) = File(dir, "text").apply { writeText(text) }

    private companion object {
        const val FAKE = "io.github.theprismsystem.savehalla.fakeemulator"
        const val ROOT = "/storage/emulated/0/Android/data/$FAKE/files/helper-loss"
        const val SAVE_ID = "4d530064"
        const val GAME = "/storage/emulated/0/Games/loss.iso"
        const val NOW = 1_700_000_000_000L
        val FILES = listOf("UDATA/$SAVE_ID/a.bin", "UDATA/$SAVE_ID/b.bin")
    }
}
