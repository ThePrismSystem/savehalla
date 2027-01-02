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
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.sourceOf
import io.github.theprismsystem.savehalla.core.backup.withCopiesSettled
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.backup.withSigilState
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.launch.LaunchAnswer
import io.github.theprismsystem.savehalla.core.launch.LaunchCheck
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.share.SameSaves
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * A device in two-way sync with one PlayStation game, in an emulator for each of [layouts], which is its package too.
 * It is a game for each of its [discs] in RomM, and they have one save file. [same] says whether the device keeps the
 * saves of its emulators the same. A save is a text file, and its text is what RomM knows it by.
 */
class SyncedDevice(
    val id: String,
    private val dir: File,
    private val romm: RommSlots,
    layouts: Set<String>,
    same: Boolean = false,
    discs: Int = 1,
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
    private val games =
        List(discs) { i ->
            val path = if (i == 0) gshe.game.path else "/g/disc${i + 1}.iso"
            gshe.copy(game = gshe.game.copy(path = path, platform = "psx"), romId = gshe.romId + i)
        }
    private val game = games.first()
    private val access = LocalRootAccess()
    private var clock = 1_800_000_000_000L
    private val file = gci(gshe)

    /** Nothing that comes down can be put in place. */
    var refusesRestores = false

    /** What the next save is sent as. */
    var unitName = "save.srm"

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
                return CollectResult.Collected(unitName, "#$text", change, text.encodeToByteArray())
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

    /**
     * The save of [from] is copied to [to]. When SaveHalla does that to keep them the same, [isShared], the new save is
     * left to the first emulator to send. Otherwise it goes up in the second one too.
     */
    fun copy(
        from: String,
        to: String,
        isShared: Boolean,
    ) {
        val save = checkNotNull(saveIn(from))
        play(to, save)
        val seen = runBlocking { look(to).first.entries }
        records.update { all ->
            val identity = checkNotNull(game.game.identity)
            val copied = all.withSigilState(to, identity, to, save.encodeToByteArray())
            games.fold(copied) { now, game ->
                val path = game.game.path
                val of = now.sourceOf(from, path, "#$save", "#$save").takeIf { isShared && it.pkg != to }
                now.withGame(path, game.romId, to) {
                    val put = it.copy(putBackHere = of == null, saveMissing = false, sigilBehind = false, copyOf = of)
                    if (of == null) put else put.copy(snapshot = it.snapshot + seen, layout = to)
                }
            }
        }
    }

    /** The save goes missing, as when the emulator's data is cleared. The look at the next start of a game notes it. */
    fun lose(layout: String) {
        File(root(layout), file).delete()
        runBlocking { records.noteMissing(layout, games, look(layout).second) }
    }

    /** The player puts [version] back from Older saves. */
    fun putBack(
        layout: String,
        version: RommSave,
    ) = runBlocking {
        val target = games.single { it.romId == version.romId }
        val located = listOf(file).filter { File(root(layout), it).exists() }
        puller.restoreVersion(PullPass(run(layout), access) { true }, target, version, located)
    }

    /** RomM's rows that the save in [layout] was last synced with, one for each disc. */
    fun rowsIn(layout: String): List<Int> =
        records.read().forPackage(layout).values.filter { it.contentHash == "#${saveIn(layout)}" }.mapNotNull {
            it.syncedRow?.id
        }

    fun saveIn(layout: String): String? = File(root(layout), file).takeIf { it.isFile }?.readText()

    private suspend fun look(layout: String): Pair<SaveSnapshot, BackupPlan> {
        val root = root(layout)
        val files =
            root.walkTopDown().filter { it.isFile }.map {
                FileEntry(it.relativeTo(root).invariantSeparatorsPath, false, it.length(), it.lastModified())
            }
        val snapshot = SaveSnapshot(files.associateBy { it.path })
        val located = games.associate { it.game.path to listOf(file).filter { file -> file in snapshot.entries } }
        val known = records.read().forPackage(layout)
        val planner = BackupPlanner { access.sha256("${root.path}/$it") }
        return snapshot to planner.plan(definition(layout), games, located, snapshot, known)
    }

    private fun run(layout: String) =
        EmulatorRun(layout, definition(layout), root(layout).path, listOf(file), emptyMap())

    suspend fun syncNow(layout: String): TwoWayResult {
        clock += 600_000
        records.update { it.withCopiesSettled(layout, settings) { clock } }
        val (snapshot, plan) = look(layout)
        val input = TwoWayInput(PullPass(run(layout), access) { true }, games, plan, snapshot) { look(layout) }
        return TwoWaySync(records, twoWay).run(input, runner, id)
    }

    fun sync(vararg layouts: String) = runBlocking { layouts.forEach { syncNow(it) } }

    /** Sends what changed without a look at RomM first, as when a part of the saves can't be read. */
    fun sendUnweighed(layout: String) =
        runBlocking {
            val plan = look(layout).second
            val look = twoWay.lastLook(run(layout), games, id)
            runner.run(run(layout), plan.unweighed(run(layout), games, records.read()), look)
        }

    fun start(layout: String): LaunchDecision =
        runBlocking {
            val glance = LaunchGlance(run(layout), games, look(layout).second)
            LaunchCheck(romm, records::read, { listOf(glance) }, { settings }).check(layout, id)
        }

    /** The popup at the start of a game gets no answer. */
    fun ignorePopup(layout: String) {
        val offer = start(layout) as? LaunchDecision.Offer ?: return
        LaunchAnswer(records, layout).leave(offer)
    }

    fun answer(
        layout: String,
        choice: Choice,
        romId: Int = game.romId,
    ) {
        val asked = questions.single { it.pkg == layout && it.romId == romId }
        records.update { checkNotNull(Conflicts.answer(it, asked, choice)) }
    }

    /** The game's record as an older version left it, without RomM's row of the save. */
    fun forgetRows() {
        records.update { all -> all.copy(games = all.games.mapValues { it.value.copy(syncedRow = null) }) }
    }

    fun keepTheSame(on: Boolean) {
        settings = settings.copy(sameSaves = SameSaves(all = on))
    }
}
