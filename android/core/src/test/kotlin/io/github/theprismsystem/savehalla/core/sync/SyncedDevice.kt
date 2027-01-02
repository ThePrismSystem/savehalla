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
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.launch.LaunchCheck
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.share.SameSaves
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * A device in two-way sync with one PlayStation game, in an emulator for each of [layouts], which is its package too.
 * [same] says whether it keeps their saves the same. A save is a text file, and its text is what RomM knows it by.
 */
class SyncedDevice(
    val id: String,
    private val dir: File,
    private val romm: RommSlots,
    layouts: Set<String>,
    same: Boolean = false,
) {
    val records = JsonFileStore(File(dir, "$id.json"), SyncRecords.serializer()) { SyncRecords() }
    var settings =
        Settings(
            deviceName = id,
            serverUrl = "https://romm.example",
            deviceId = id,
            backupStarted = true,
            watched = layouts,
            mode = SyncMode.TWO_WAY,
            sameSaves = SameSaves(all = same),
        )
    private val game = gshe.copy(game = gshe.game.copy(platform = "psx"))
    private val access = LocalRootAccess()
    private var clock = 1_800_000_000_000L
    private val file = gci(gshe)

    /** Nothing that comes down can be put in place. */
    var refusesRestores = false

    val questions: Collection<Conflict> get() = records.read().conflicts.values

    private fun definition(layout: String) =
        dolphin.copy(layout = layout, platforms = listOf("psx"), states = emptyList())

    private fun root(layout: String) = File(dir, "$id/$layout").also { it.mkdirs() }

    private val sigil =
        object : SaveCollector, SaveRestorer {
            override fun collect(
                request: CollectRequest,
                into: File,
            ): CollectResult {
                val text = File(request.saveRoot, file).readText()
                into.writeText(text)
                val isSame = request.state?.decodeToString() == text
                val change = if (isSame) SaveChange.UNCHANGED else SaveChange.CHANGED
                return CollectResult.Collected("save.srm", "#$text", change, text.encodeToByteArray())
            }

            override fun cardIds(
                layout: String,
                saveRoot: String,
                cardPath: String,
            ) = emptyList<String>()

            override fun subdirs(layout: String) = listOf("GC")

            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                if (refusesRestores) return RestoreResult.Refused(Refusal.Uncollected("no space"))
                val to = File(request.collect.saveRoot, file)
                request.note(to.path)
                to.parentFile.mkdirs()
                to.writeText(unit.readText())
                return RestoreResult.Restored(unit.readBytes())
            }
        }

    private val puller =
        PullRunner(
            romm,
            sigil,
            records,
            { settings },
            PullEnvironment(safetyIn(File(dir, "$id/safety")) { clock }, { clock }, File(dir, "$id/pull")),
        )
    private val runner =
        BackupRunner(
            sigil,
            romm,
            records,
            { settings },
            BackupEnvironment(File(dir, "$id/tmp"), { "1" }, { clock }) { path, into -> access.copy(path, into) },
        )
    private val twoWay = TwoWay(romm, puller) { false }

    fun play(
        layout: String,
        save: String,
    ) {
        clock += 60_000
        File(root(layout), file).run {
            parentFile.mkdirs()
            writeText(save)
            setLastModified(clock)
        }
    }

    fun saveIn(layout: String): String? = File(root(layout), file).takeIf { it.isFile }?.readText()

    private suspend fun look(layout: String): Pair<SaveSnapshot, BackupPlan> {
        val root = root(layout)
        val files =
            root.walkTopDown().filter { it.isFile }.map {
                FileEntry(it.relativeTo(root).invariantSeparatorsPath, false, it.length(), it.lastModified())
            }
        val snapshot = SaveSnapshot(files.associateBy { it.path })
        val located = mapOf(game.game.path to listOf(file).filter { it in snapshot.entries })
        val known = records.read().forPackage(layout)
        val planner = BackupPlanner { access.sha256("${root.path}/$it") }
        return snapshot to planner.plan(definition(layout), listOf(game), located, snapshot, known)
    }

    private fun run(layout: String) =
        EmulatorRun(layout, definition(layout), root(layout).path, listOf(file), emptyMap())

    suspend fun syncNow(layout: String): TwoWayResult {
        val (snapshot, plan) = look(layout)
        val input = TwoWayInput(PullPass(run(layout), access) { true }, listOf(game), plan, snapshot) { look(layout) }
        return TwoWaySync(records, twoWay).run(input, runner, id)
    }

    fun sync(vararg layouts: String) = runBlocking { layouts.forEach { syncNow(it) } }

    /** Sends what changed without a look at RomM first, as when a part of the saves can't be read. */
    fun sendUnweighed(layout: String) =
        runBlocking {
            val plan = look(layout).second
            val look = twoWay.lastLook(run(layout), listOf(game), id)
            runner.run(run(layout), plan.unweighed(run(layout), listOf(game), records.read()), look)
        }

    fun start(layout: String): LaunchDecision =
        runBlocking {
            val glance = LaunchGlance(run(layout), listOf(game), look(layout).second)
            LaunchCheck(romm, records::read, { listOf(glance) }, { settings }).check(layout, id)
        }

    fun answer(
        layout: String,
        choice: Choice,
    ) {
        val asked = records.read().conflicts.getValue(ConflictKey(GameKey(layout, game.game.path)))
        records.update { checkNotNull(Conflicts.answer(it, asked, choice)) }
    }

    fun keepTheSame(on: Boolean) {
        settings = settings.copy(sameSaves = SameSaves(all = on))
    }
}
