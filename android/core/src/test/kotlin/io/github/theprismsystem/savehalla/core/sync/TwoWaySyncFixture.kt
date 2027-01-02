package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupEnvironment
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.BackupPlanner
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SaveUploader
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.romm.SaveUpload
import io.github.theprismsystem.savehalla.core.romm.StateUpload
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.assertNotNull

/** One game on a device in two-way sync, with a stand-in for sigil and for RomM. */
abstract class TwoWaySyncFixture {
    protected val dir: File = Files.createTempDirectory("twoway").toFile()
    protected val root = File(dir, "root").also { it.mkdirs() }
    protected val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    protected val settings =
        JsonFileStore(File(dir, "settings.json"), Settings.serializer()) {
            Settings(
                deviceName = "Thor",
                serverUrl = "https://romm.example",
                deviceId = DEVICE,
                backupStarted = true,
                watched = setOf(PKG),
                mode = SyncMode.TWO_WAY,
            )
        }
    protected val access = LocalRootAccess()
    protected open val definition = dolphin
    protected open val game = gshe

    /** What pulls write through. A test swaps it to lose the helper mid-pull. */
    protected var pullAccess: SaveRootAccess = access
    protected var running = emptySet<String>()
    protected var collected: CollectResult =
        CollectResult.Collected(
            "save.gci",
            "local-hash",
            SaveChange.CHANGED,
            byteArrayOf(1),
        )
    protected val uploads = mutableListOf<SaveUpload>()
    protected val stateUploads = mutableListOf<StateUpload>()
    protected var refuseUpload: RommException? = null
    protected val restores = mutableListOf<RestoreRequest>()
    protected var restoreResult: RestoreResult = RestoreResult.Restored(byteArrayOf(2))
    protected val source = FakeSource()

    /** RomM refuses each upload that doesn't say to overwrite, as when the slot's newest save is new to this device. */
    protected var refusesStale = false

    /** Run while a backup collects, or after a restore, as another sync or the player would. */
    protected var duringCollect: () -> Unit = {}
    protected var afterRestore: () -> Unit = {}

    protected val collector =
        object : SaveCollector {
            override fun collect(
                request: CollectRequest,
                into: File,
            ): CollectResult {
                into.writeText("unit")
                duringCollect()
                return collected
            }

            override fun cardIds(
                layout: String,
                saveRoot: String,
                cardPath: String,
            ) = emptyList<String>()

            override fun subdirs(layout: String) = listOf("GC")
        }

    protected val uploader =
        object : SaveUploader {
            override suspend fun uploadSave(upload: SaveUpload): RommSave {
                refuseUpload?.let { throw it }
                if (refusesStale && !upload.overwrite) throw RommException.Conflict("moved on")
                uploads += upload
                return RommSave(
                    80,
                    upload.fileName,
                    upload.slot,
                    "now",
                    upload.contentHash,
                    upload.romId,
                    upload.emulator,
                    DEVICE,
                )
            }

            override suspend fun uploadState(upload: StateUpload): RommState {
                stateUploads += upload
                return RommState(
                    9,
                    upload.fileName,
                    "now",
                    upload.romId,
                    "romm-${upload.fileName}",
                    upload.emulator,
                    DEVICE,
                )
            }
        }

    protected val restorer =
        object : SaveRestorer {
            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                restores += request
                if (restoreResult is RestoreResult.Restored) File(root, gci(gshe)).writeText("restored save")
                afterRestore()
                return restoreResult
            }
        }

    protected inner class FakeSource : SaveSource {
        var saves = listOf<RommSave>()
        var states = listOf<RommState>()
        var fail: RommException? = null
        var downloadFail: RommException? = null
        var stateDownloadFail: RommException? = null
        var listings = 0

        /** Run once a list of saves is ready to go. */
        var duringListing: () -> Unit = {}

        /** Run once a save or state has come down, before anything is written. */
        var duringDownload: () -> Unit = {}
        var duringStateDownload: () -> Unit = {}

        override suspend fun saves(
            romIds: List<Int>,
            slot: String,
            deviceId: String,
        ): List<RommSave> {
            listings++
            fail?.let { throw it }
            return saves.filter { it.romId in romIds && it.slot == slot }.also { duringListing() }
        }

        override suspend fun states(romIds: List<Int>) = states.filter { it.romId in romIds }

        override suspend fun downloadSave(
            id: Int,
            deviceId: String,
            into: File,
        ) {
            downloadFail?.let { throw it }
            into.writeText("unit $id")
            duringDownload()
        }

        override suspend fun downloadState(
            id: Int,
            into: File,
        ) {
            stateDownloadFail?.let { throw it }
            into.writeText("state $id")
            duringStateDownload()
        }
    }

    protected val puller =
        PullRunner(
            source,
            restorer,
            records,
            settings::read,
            PullEnvironment(safetyIn(File(dir, "safety")) { NOW }, { NOW }, File(dir, "pull"), collector = collector),
        )
    protected val twoWay = TwoWaySync(records, TwoWay(source, puller) { it in running })
    protected val runner =
        BackupRunner(
            collector,
            uploader,
            records,
            settings::read,
            BackupEnvironment(File(dir, "tmp"), { "5.0" }, { NOW }) { path, into -> access.copy(path, into) },
        )

    init {
        write(gci(gshe), "my save")
    }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    protected fun write(
        path: String,
        text: String,
    ) = File(root, path).also { it.parentFile.mkdirs() }.writeText(text)

    protected suspend fun scan(
        from: File = root,
        pkg: String = PKG,
    ): Pair<SaveSnapshot, BackupPlan> {
        val snapshot =
            SaveSnapshot(
                from
                    .walkTopDown()
                    .filter { it.isFile }
                    .map {
                        FileEntry(
                            it.relativeTo(from).invariantSeparatorsPath,
                            false,
                            it.length(),
                            it.lastModified(),
                        )
                    }.associateBy { it.path },
            )
        val located = mapOf(gshe.game.path to listOf(gci(gshe)).filter { it in snapshot.entries })
        val plan =
            BackupPlanner {
                access.sha256("${from.path}/$it")
            }.plan(definition, listOf(game), located, snapshot, records.read().forPackage(pkg))
        return snapshot to plan
    }

    protected fun sync(
        from: File = root,
        pkg: String = PKG,
    ): TwoWayResult =
        runBlocking {
            val (snapshot, plan) = scan(from, pkg)
            val run = EmulatorRun(pkg, definition, from.path, snapshot.entries.keys.sorted(), emptyMap())
            val pass = PullPass(run, pullAccess) { pkg !in running }
            twoWay.run(
                TwoWayInput(pass, listOf(game), plan, snapshot) { scan(from, pkg) },
                runner,
                DEVICE,
            )
        }

    /** A record of the save in [from] as it is on disk now, synced to [slot] with [hash] by [pkg]. */
    protected fun synced(
        hash: String = "synced",
        slot: String = "autosave",
        from: File = root,
        pkg: String = PKG,
    ) = runBlocking {
        val (snapshot, _) = scan(from, pkg)
        records.update {
            it.withGame(gshe.game.path, 1, pkg) { _ ->
                GameRecord(1, snapshot.entries, hash, 1, pkg = pkg, slot = slot)
            }
        }
    }

    protected fun changeHere() {
        File(
            root,
            gci(gshe),
        ).also { it.writeText("my newer save") }.setLastModified(System.currentTimeMillis() + 60_000)
    }

    protected fun remote(
        hash: String,
        id: Int = 70,
    ) = RommSave(id, "save.zip", "autosave", "2026-12-23T10:00:00", hash, 1, LAYOUT, "dev-2", "Odin")

    /** RomM's list once another device sent [hash] after the save that [synced] tells of. */
    protected fun newerInRomm(hash: String = "theirs") =
        listOf(remote("synced", 69).copy(updatedAt = "2026-12-23T09:00:00"), remote(hash))

    protected fun record() = assertNotNull(records.read().game(PKG, gshe.game.path))

    protected val saveKey = ConflictKey(GameKey(PKG, gshe.game.path))

    /** Answers the question that waits under [key]. */
    protected fun give(
        choice: Choice,
        key: ConflictKey = saveKey,
    ) {
        records.update { assertNotNull(Conflicts.answer(it, it.conflicts.getValue(key), choice)) }
    }

    protected companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
        const val OTHER = "com.joeyos.dolphinemu"
        const val LAYOUT = "dolphin_standalone"
        const val DEVICE = "dev-1"
        const val NOW = 5_000L
    }
}
