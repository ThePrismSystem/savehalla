package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.QuietWaiter
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.withCopiesSettled
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.SaveModel
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.definitions.unreadNotes
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.LaunchGlances
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.retroarch.CorePlan
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File

/** Reading and writing an emulator's save root: through the root helper, or directly for shared storage. */
interface SaveRootAccess {
    /** Where [path] really is, when settings of the emulator move it out of the save root. */
    fun realPath(path: String): String = path

    suspend fun exists(path: String): Boolean

    suspend fun readText(path: String): String?

    /**
     * Entries below [root], relative to it, at most [maxDepth] levels down, and whether the list
     * stops short. Null when [root] isn't a folder.
     */
    suspend fun walk(
        root: String,
        maxDepth: Int,
    ): Walked?

    suspend fun copy(
        path: String,
        into: File,
    )

    suspend fun sha256(path: String): String

    /** Puts [from]'s bytes at [path] whole, making its folders as needed. */
    suspend fun write(
        path: String,
        from: File,
    )

    suspend fun remove(path: String)

    /** The folders of the SD cards that are in, the one Android lists first leading. */
    suspend fun cards(): List<String> = emptyList()

    /** The folders the player gave [pkg] access to, or null when that isn't known. */
    suspend fun grants(pkg: String): FolderGrants? = null
}

/** When the game folders were last scanned, RomM's games last read, and the helper last told what to watch started. */
@Serializable
data class RefreshTimes(
    val libraryMs: Long = 0,
    val catalogMs: Long = 0,
    val helperStartedMs: Long = 0,
    /** Counts the times a new look was asked for. A look that began before one doesn't answer it. */
    val asked: Int = 0,
    /** When the files that gave no ID were last to be opened again. */
    val retriedMs: Long = 0,
) {
    /** The game folders are to be scanned again at the next sync. */
    fun rescan() = copy(libraryMs = 0, asked = asked + 1)

    /** RomM's games are to be read again at the next sync. */
    fun reread() = copy(catalogMs = 0, asked = asked + 1)
}

/** Notes a look that began at [began], unless another was asked for since. */
internal fun JsonFileStore<RefreshTimes>.looked(
    began: RefreshTimes,
    change: (RefreshTimes) -> RefreshTimes,
) = update { if (it.asked == began.asked) change(it) else it }

data class SyncStores(
    val settings: JsonFileStore<Settings>,
    val records: JsonFileStore<SyncRecords>,
    val library: JsonFileStore<LibraryIndex>,
    val answers: JsonFileStore<MatchAnswers>,
    val times: JsonFileStore<RefreshTimes>,
)

data class SyncClock(
    val now: () -> Long,
    val sleep: suspend (Long) -> Unit,
)

sealed interface SyncResult {
    /**
     * [needsAnswer] holds the paths of games that match several RomM games. [pulled] counts what
     * came down from RomM, and [deferred] the games whose newer copy waits for the emulator to
     * close.
     */
    data class Ran(
        val outcome: BackupOutcome,
        val needsAnswer: List<String>,
        val pulled: Int = 0,
        val deferred: List<String> = emptyList(),
        /** Why only a backup ran, when RomM wouldn't list its saves for two-way sync. */
        val fallback: String? = null,
    ) : SyncResult {
        /** This result with [note] ahead of whatever else the player hears of the run. */
        fun telling(note: String) = copy(fallback = listOfNotNull(note, fallback).joinToString(" "))
    }

    /** [note] is for the player all the same, as of a save that went back before the run stopped. */
    data class Skipped(
        val reason: SkipReason,
        val note: String? = null,
    ) : SyncResult

    companion object {
        /** Runs of one emulator's core groups as one: counts added up, and the first that didn't finish decides. */
        fun merge(
            runs: List<Ran>,
            needsAnswer: List<String>,
        ): Ran {
            val stopped = runs.map { it.outcome }.firstOrNull { it !is BackupOutcome.Done }
            val done = runs.map { it.outcome }.filterIsInstance<BackupOutcome.Done>()
            val outcome = stopped ?: BackupOutcome.Done(done.sumOf { it.uploaded }, done.sumOf { it.unchanged })
            val fallback =
                runs
                    .mapNotNull { it.fallback }
                    .distinct()
                    .joinToString(" ")
                    .ifEmpty { null }
            return Ran(outcome, needsAnswer, runs.sumOf { it.pulled }, runs.flatMap { it.deferred }, fallback)
        }
    }
}

/** NO_SAVE_ROOT is for an emulator whose save folder was never there. One that is gone fails the run. */
enum class SkipReason { NOT_WATCHED, NOT_STARTED, NOT_SUPPORTED, NO_SAVE_ROOT, SYNCS_ITSELF, RUNNING, NEW_FOLDERS }

/** When a run stops before it reads or writes a save. */
class StopWhen(
    /** The emulator runs. */
    val running: (suspend (String) -> Boolean)? = null,
    /** The saves are in folders that weren't known. The caller takes their locks too, then runs again. */
    val foldersAreNew: Boolean = false,
)

/**
 * Backs up one emulator after it closes. It finds the save root, refreshes the game list and RomM's
 * games once a day, and matches the games. Then it waits until the save root is quiet and uploads
 * what changed.
 */
class EmulatorSync(
    internal val stores: SyncStores,
    private val definitions: List<EmulatorDefinition>,
    internal val scanner: LibraryScanner,
    internal val catalog: CatalogSync,
    internal val collector: SaveCollector,
    private val clock: SyncClock,
) {
    internal val matched = MatchedGames(stores, scanner.reader)
    private val scans = LibraryScans(stores, scanner, clock)

    /** Backs up [pkg]. With [twoWay], and two-way sync on, newer saves in RomM come back too. */
    suspend fun sync(
        pkg: String,
        access: SaveRootAccess,
        runner: BackupRunner,
        twoWay: TwoWay? = null,
        stop: StopWhen = StopWhen(),
    ): SyncResult {
        val definition = definitions.forPackage(pkg)
        val skip = skipReason(pkg, definition) ?: SkipReason.RUNNING.takeIf { stop.running?.invoke(pkg) == true }
        return if (skip != null) {
            SyncResult.Skipped(skip)
        } else {
            val result = withRoot(checkNotNull(definition), pkg, access, Runners(runner, twoWay, stop))
            // What a pull left because the emulator was turned off, or its mode changed, waits for nothing.
            val pulls = stores.settings.read().pullsFor(pkg)
            if (result is SyncResult.Ran && !pulls) result.copy(deferred = emptyList()) else result
        }
    }

    /**
     * What the launch check needs, one glance per save folder: the stored library and RomM games,
     * and one walk of the folder. RetroArch and WatermelonDS get one per group of games, as a sync
     * groups them.
     *
     * There is no refresh, no hashing, no wait for the root to be quiet, and no states. A folder
     * whose walk stopped short, or with a card that can't be read, gets no glance. A save missed
     * there would be written over without a copy.
     */
    suspend fun glance(
        pkg: String,
        access: SaveRootAccess,
    ): LaunchGlances {
        val definition = definitions.forPackage(pkg)?.takeIf { skipReason(pkg, it) == null }
        val found = definition?.let { access.saveRoot(it, pkg) }
        return when {
            definition == null || found == null -> LaunchGlances(emptyList())
            stores.isDoubtful(definition, pkg, found) ->
                LaunchGlances(emptyList(), "${definition.name}'s settings no longer name the folder its saves were in.")
            else -> glanceAt(definition, pkg, found.path, access)
        }
    }

    private suspend fun glanceAt(
        definition: EmulatorDefinition,
        pkg: String,
        root: String,
        access: SaveRootAccess,
    ): LaunchGlances {
        val watch = WalkWatch(access)
        val redirects = watch.redirectsFor(definition, pkg, root)
        val routed = redirects.over(watch, root)
        val places =
            when (val model = definition.saveModel) {
                SaveModel.Plain -> listOf(SyncPlace(definition, root, redirects = redirects))
                is SaveModel.Grouped ->
                    when (val plan = corePlan(stores, model, definition.at(pkg, root, redirects), routed)) {
                        CorePlan.SyncsItself -> emptyList()
                        is CorePlan.Groups -> plan.groups.map(SyncPlace::of)
                    }
            }
        watch.cut.firstOrNull()?.let { return LaunchGlances(emptyList(), unreadFolder(it)) }
        val all = matched.targets(definition, pkg, catalog.cached(), hash = false).first
        val leftOut = settleAcross(places, all, pkg, routed).leftOut
        val problems = mutableListOf<String>()
        val seen =
            places.mapNotNull {
                glanceOf(it, all.filter { game -> game.game.path !in leftOut }, pkg, routed, problems::add)
            }
        return LaunchGlances(seen, problems.firstOrNull())
    }

    /**
     * [OneFilePerRom] over the games of different [places], such as a game set to another core than
     * a hack of it. [PlaceScan] settles those of one place.
     */
    internal suspend fun settleAcross(
        places: List<SyncPlace>,
        all: List<GameTarget>,
        pkg: String,
        access: SaveRootAccess,
    ): OneFilePerRom.Settled {
        val members = places.map { it to it.matched(all) }
        val times = members.flatMap { (_, games) -> games.map { it.romId }.distinct() }.groupingBy { it }.eachCount()
        val sharing = members.map { (place, games) -> place to games.filter { times.getValue(it.romId) > 1 } }
        val files = HashMap<String, Set<String>>()
        sharing.filter { it.second.isNotEmpty() }.forEach { (place, games) ->
            val scan = PlaceScan(stores, place, access, games, place.cards(collector)::ids)
            val (_, plan) =
                scan.placed(place.look(place.folders(collector), place.reach(access)), pkg)
            games.forEach { files[it.game.path] = plan.filesOf(it) }
        }
        return OneFilePerRom.settle(sharing.flatMap { it.second }) { files[it.game.path].orEmpty() }
    }

    private suspend fun glanceOf(
        place: SyncPlace,
        all: List<GameTarget>,
        pkg: String,
        routed: SaveRootAccess,
        problem: (String) -> Unit,
    ): LaunchGlance? {
        val root = place.root
        val access = place.reach(routed)
        val saves = place.definition.copy(states = emptyList())
        val cards = place.cards(collector)
        val snapshot =
            place.look(place.named?.let(::listOf) ?: collector.subdirs(saves.layout), access)
        val (games, shared) = place.withoutShared(all, snapshot, stores.foldersInUse())
        if (shared.isNotEmpty()) problem(sharedFoldersNote(saves.name, shared))
        val scan = PlaceScan(stores, place.copy(definition = saves), access, games, cards::ids)
        val scanned = if (snapshot.truncated) null else scan.plan(snapshot, pkg)
        return if (scanned == null || cards.unreadable.isNotEmpty()) {
            val card = cards.unreadable.keys.firstOrNull()
            problem(
                if (card ==
                    null
                ) {
                    unreadFolder(root)
                } else {
                    "SaveHalla can't read the memory card $card."
                },
            )
            null
        } else {
            val watch = WalkWatch(access)
            val run = place.runOf(place.definition.runOf(pkg, root, snapshot, watch, scanned.targets), games)
            val cut = watch.cut.firstOrNull()?.also { problem(unreadFolder(it)) }
            if (cut == null) LaunchGlance(run, scanned.targets, profiled(run, scanned)) else null
        }
    }

    internal class Runners(
        val backup: BackupRunner,
        val twoWay: TwoWay?,
        val stop: StopWhen,
    )

    private fun skipReason(
        pkg: String,
        definition: EmulatorDefinition?,
    ): SkipReason? {
        val settings = stores.settings.read()
        return when {
            pkg !in settings.watched -> SkipReason.NOT_WATCHED
            !settings.backsUp(pkg) -> SkipReason.NOT_STARTED
            definition == null -> SkipReason.NOT_SUPPORTED
            else -> null
        }
    }

    private suspend fun withRoot(
        definition: EmulatorDefinition,
        pkg: String,
        access: SaveRootAccess,
        runner: Runners,
    ): SyncResult {
        var putBack = PutBacks.Done()
        return try {
            val root = stores.rootOfRun(definition, pkg, access)
            if (root == null) {
                stores.records.update { it.copy(notSetUp = it.notSetUp + pkg) }
                SyncResult.Skipped(SkipReason.NO_SAVE_ROOT)
            } else {
                stores.records.update { it.copy(notSetUp = it.notSetUp - pkg) }
                val watch = WalkWatch(access)
                val redirects = watch.redirectsFor(definition, pkg, root)
                val routed = redirects.over(access, root)
                if (definition.saveModel is SaveModel.Plain) {
                    stores.noteFolders(pkg, redirects.outside(root) + root, runner.stop)
                }
                val cardNote = watch.homesOnMissingCard(definition, pkg, stores.records.read(), redirects)
                EmulatorFolders(stores, scanner).note(definition, pkg, root, redirects.over(watch, root))
                // Before reading RomM: a save half written by a restore goes back even with RomM down.
                // Not under a running emulator, which would write its own over it.
                val closed = runner.twoWay?.takeIf { stores.hasPutBack(pkg) && !it.running(pkg) }
                putBack =
                    closed
                        ?.puller
                        ?.putBacks
                        ?.pending(
                            pkg,
                            redirects
                                .withGames(definition, pkg, root, stores.library.read().games)
                                .over(access, root)
                                .overParts(definition, pkg, root),
                        ) ?: PutBacks.Done()
                scanner.keys.offer(watch.keysOf(definition, pkg))
                refresh(definition, pkg)
                stores.readN64Names(definition, scanner.reader, runner.backup.step)
                stores.records.update { it.withCopiesSettled(pkg, stores.settings.read(), clock.now) }
                val result =
                    when (val model = definition.saveModel) {
                        SaveModel.Plain ->
                            backUp(
                                SyncPlace(definition, root, redirects = redirects, cut = watch.cut),
                                pkg,
                                routed,
                                runner,
                            )
                        is SaveModel.Grouped ->
                            GroupedRun(this, model, definition.at(pkg, root, redirects), routed, runner).run(watch.cut)
                    }
                val notes =
                    listOfNotNull(putBack.note(), routed.lostFolderNote(definition, pkg), cardNote) +
                        access.homeFolders(definition, pkg, root).notes()
                if (result is SyncResult.Ran) notes.foldRight(result) { note, ran -> ran.telling(note) } else result
            }
        } catch (_: NewFolders) {
            SyncResult.Skipped(SkipReason.NEW_FOLDERS, putBack.note())
        } catch (_: HelperUnavailable) {
            // Whatever was left goes in the next run, once the helper is back.
            SyncResult.Ran(BackupOutcome.Retry(HelperGone.MESSAGE), emptyList())
        } catch (_: RommException.Unauthorized) {
            // RomM refused the token before any upload could, as when reading its games.
            SyncResult.Ran(BackupOutcome.SignedOut, emptyList())
        }
    }

    internal suspend fun backUp(
        place: SyncPlace,
        pkg: String,
        access: SaveRootAccess,
        runner: Runners,
    ): SyncResult.Ran {
        val definition = place.definition
        val root = place.root
        val group = place.group
        val folders = place.folders(collector)
        val snapshot = QuietWaiter({ place.look(folders, access) }, clock.sleep).await()
        val cards = place.cards(collector)
        SavedGames(stores, scanner.reader, definition, pkg, stores.searchFor(pkg, catalog.cached(), runner.backup.step))
            .note(place.area(snapshot, collector, cards::ids), only = group == null)
        val (all, needsAnswer) = matched.targets(definition, pkg, catalog.cached(), step = runner.backup.step)
        stores.giveAddOnsToTheirGames(pkg, all)
        val (games, shared) = place.withoutShared(all, snapshot, stores.foldersInUse())
        stores.leaveAlone(pkg, shared.keys)
        stores.keyStatesByFile(pkg, definition, games)
        stores.forgetLaterDiscs(pkg, games)
        if (group == null) stores.noteLeftOut(pkg, all, shared.keys) else stores.noteShared(pkg, shared.keys)
        val scan = PlaceScan(stores, place, access, games, cards::ids)
        val scanned = scan.plan(snapshot, pkg)
        stores.dropQuestions(pkg, scanned.settled.leftOut)
        stores.forgetGoneStates(pkg, games, snapshot)
        val watch = WalkWatch(access)
        val settings = stores.settings.read()
        val run =
            place
                .runOf(definition.runOf(pkg, root, snapshot, watch, scanned.targets), games)
        val short = if (snapshot.truncated) root else (place.cut + watch.cut).firstOrNull()
        val plan = profiled(run, scanned)
        stores.records.noteProfile(pkg, scanned.targets, plan, settings.profileOf(pkg, run.profile).orEmpty())
        val deviceId = settings.signedIn?.deviceId
        val pulls = settings.pullsFor(pkg) && deviceId != null
        // A save the walk missed or on a card that can't be read would look absent here and be pulled
        // over without a safety copy.
        val twoWay = runner.twoWay?.takeIf { pulls && short == null && cards.unreadable.isEmpty() }
        val result =
            if (twoWay != null && deviceId != null) {
                val pass = stores.passOver(run, place.over(run, access), twoWay)
                val input =
                    TwoWayInput(pass, scanned.targets, plan, snapshot) {
                        cards.forget()
                        place.lookAgain(folders, access, pkg).let { it to scan.plan(it, pkg).plan }
                    }
                TwoWaySync(stores.records, twoWay).run(input, runner.backup, deviceId)
            } else {
                val known = stores.records.read().forPackage(pkg)
                val source = runner.twoWay?.source?.takeUnless { pulls }
                val all = plan.withLost(source, scanned.targets, known, settings, run.definition.layout)
                TwoWayResult(runner.backup.run(run, all.withoutOld(run, known)))
            }
        val outcome = result.outcome
        stores.notePlaces(run, scanned.targets, plan)
        stores.records.update { all ->
            val asked = all.withProfileQuestion(pkg, outcome, settings.profiles[pkg])
            // A core's folder isn't the emulator's. Its run notes that one at the end.
            if (group == null) asked.copy(saveRoots = asked.saveRoots + (pkg to root)) else asked
        }
        val needs = (if (group == null) needsAnswer else emptyList()) + scanned.settled.ask
        val notes = placeNotes(definition.name, short, cards.unreadable, shared, pulls)
        val told = (notes + definition.unreadNotes(snapshot.files)).joinToString(" ").ifEmpty { result.fallback }
        return SyncResult.Ran(outcome, needs, result.pulled, result.deferred, told)
    }

    /** [scanned]'s plan, with the saves of the profile now in use where the last sync had another's. */
    private fun profiled(
        run: EmulatorRun,
        scanned: Scanned,
    ): BackupPlan {
        val profile =
            stores.settings
                .read()
                .profileOf(run.pkg, run.profile)
                .orEmpty()
        return scanned.plan.forProfile(profile, scanned.targets, stores.records.read().forPackage(run.pkg))
    }

    /**
     * Lists the game folders and rereads RomM's games when a day has passed. RomM's games are read again
     * sooner while a game with saves isn't among them, as the player may have added it since. Asks every
     * time which games RomM has saves of. When RomM fails, the last copy stays.
     */
    private suspend fun refresh(
        definition: EmulatorDefinition,
        pkg: String,
    ) {
        val platforms = stores.settings.read().watchedPlatforms(definitions)
        val now =
            coroutineScope {
                // The first read of a large RomM takes minutes, so it goes on beside the scan.
                if (!catalog.covers(platforms)) {
                    launch {
                        catalog.upToDate(
                            platforms,
                            stores.times,
                            clock.now(),
                            DAY_MS,
                            definition.platforms.toSet(),
                        )
                    }
                }
                scans.scanWhenDue()
            }
        stores.forgetUnplayable(definition, pkg)
        // Another watched emulator's games missing from the copy don't stop this one's run.
        catalog.upToDate(
            platforms,
            stores.times,
            now,
            if (matched.anyMissing(definition, pkg, catalog.cached())) SOON_MS else DAY_MS,
            needed = definition.platforms.toSet(),
        )
        catalog.refreshSaved()
    }

    private companion object {
        const val SOON_MS = 15L * 60 * 1000
    }
}

/** Asked again before each write, as the player can start the emulator meanwhile, or turn it off. */
private fun SyncStores.passOver(
    run: EmulatorRun,
    access: SaveRootAccess,
    twoWay: TwoWay,
) = PullPass(run, access) { settings.read().pullsFor(run.pkg) && !twoWay.running(run.pkg) }

internal fun SyncStores.searchFor(
    pkg: String,
    catalog: RommCatalog,
    step: (SyncStep) -> Unit,
) = GameSearch(catalog, settings.read().pullsFor(pkg), step)

private fun SyncStores.hasPutBack(pkg: String): Boolean =
    records
        .read()
        .pendingPutBacks.keys
        .any { it.pkg == pkg }
