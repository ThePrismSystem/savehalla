package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.QuietWaiter
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.withCopiesSettled
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.SaveModel
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.LaunchGlances
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.retroarch.CorePlan
import io.github.theprismsystem.savehalla.core.retroarch.namesakes
import io.github.theprismsystem.savehalla.core.romm.RommException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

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
    private val waiting = WaitingPutBacks(stores, definitions)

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
        val found = definition?.let { stores.foundRoot(it, pkg, access) }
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
        val plan =
            (definition.saveModel as? SaveModel.Grouped)?.let {
                corePlan(stores, it, definition.at(pkg, root, redirects), routed)
            }
        val places =
            when (plan) {
                null -> listOf(SyncPlace(definition, root, redirects = redirects))
                CorePlan.SyncsItself -> emptyList()
                is CorePlan.Groups -> plan.groups.map(SyncPlace::of)
            }
        watch.cut.firstOrNull()?.let { return LaunchGlances(emptyList(), unreadFolder(it)) }
        val found = matched.targets(definition, pkg, catalog.cached(), hash = false).first
        val held =
            stores.heldBack(definition.at(pkg, root, redirects), found, access) + plan?.namesakes(found).orEmpty()
        val all = found.filter { it.game.path !in held }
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
        var isSure = true
        sharing.filter { it.second.isNotEmpty() }.forEach { (place, games) ->
            val cards = place.cards(collector)
            val snapshot = place.look(place.folders(collector), place.reach(access))
            val plan = PlaceScan(stores, place, access, games, cards::ids).placed(snapshot, pkg).plan
            games.forEach { files[it.game.path] = plan.filesOf(it) }
            if (snapshot.truncated || cards.unreadable.isNotEmpty()) isSure = false
        }
        return OneFilePerRom
            .settle(sharing.flatMap { it.second }) { files[it.game.path].orEmpty() }
            .copy(isSure = isSure)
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
            problem(card?.let { "SaveHalla can't read the memory card $it." } ?: unreadFolder(root))
            null
        } else {
            val watch = WalkWatch(access)
            val run = place.runOf(place.definition.runOf(pkg, root, snapshot, watch, scanned.targets), games)
            val cut = watch.cut.firstOrNull()?.also { problem(unreadFolder(it)) }
            if (cut == null) {
                LaunchGlance(run, scanned.targets, profiled(run, scanned), scanned.halfRestored.keys)
            } else {
                null
            }
        }
    }

    internal class Runners(
        val backup: BackupRunner,
        val twoWay: TwoWay?,
        val stop: StopWhen,
        /** As [TwoWaySync] asks it. */
        val sameGames: suspend (Set<Int>) -> Boolean = { true },
    ) {
        val ages get() = twoWay?.puller?.putBacks?.ages
    }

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
    ): SyncResult =
        try {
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
                val unread = EmulatorFolders(stores, scanner).note(definition, pkg, root, redirects.over(watch, root))
                // Before reading RomM: a save half written by a restore goes back even with RomM down.
                val putBack = waiting.putBack(definition.at(pkg, root, redirects), access, runner.twoWay)
                scanner.keys.offer(watch.keysOf(definition, pkg))
                val result =
                    notingMissing(pkg, access, runner) {
                        refresh(definition, pkg)
                        stores.readN64Names(definition, scanner.reader, runner.backup.step)
                        stores.records.update { it.withCopiesSettled(pkg, stores.settings.read(), clock.now) }
                        withSameGames({ refresh(definition, pkg, afresh = true) }) { sameGames ->
                            val checked = Runners(runner.backup, runner.twoWay, runner.stop, sameGames)
                            runIn(definition.at(pkg, root, redirects), routed, checked, watch.cut)
                        }
                    }
                val notes =
                    listOfNotNull(putBack.note(), routed.lostFolderNote(definition, pkg), cardNote, unread) +
                        access.homeFolders(definition, pkg, root).notes()
                val told = (result as? SyncResult.Ran)?.let { notes.foldRight(it) { note, ran -> ran.telling(note) } }
                told?.let { waiting.tell(pkg, it) } ?: result
            }
        } catch (_: NewFolders) {
            SyncResult.Skipped(SkipReason.NEW_FOLDERS)
        } catch (_: HelperUnavailable) {
            // Whatever was left goes in the next run, once the helper is back.
            SyncResult.Ran(BackupOutcome.Retry(HelperGone.MESSAGE), emptyList())
        } catch (_: RommException.Unauthorized) {
            // RomM refused the token before any upload could, as when reading its games.
            SyncResult.Ran(BackupOutcome.SignedOut, emptyList())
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
        val held = place.held ?: stores.heldBack(place.at(pkg), all, access, games, runner.ages)
        val scan = PlaceScan(stores, place, access, games.filter { it.game.path !in held }, cards::ids)
        val found = scan.plan(snapshot, pkg)
        stores.forgetGoneStates(pkg, games, snapshot)
        val watch = WalkWatch(access)
        val settings = stores.settings.read()
        val run =
            place
                .runOf(definition.runOf(pkg, root, snapshot, watch, found.targets), games)
        val short = if (snapshot.truncated) root else (place.cut + watch.cut).firstOrNull()
        val isWhole = short == null && cards.unreadable.isEmpty()
        val scanned = if (isWhole) found else found.partly()
        val plan = profiled(run, scanned)
        stores.records.noteProfile(pkg, scanned.targets, plan, settings.profileOf(pkg, run.profile).orEmpty())
        val deviceId = settings.signedIn?.deviceId
        val pulls = settings.pullsFor(pkg) && deviceId != null
        // A save the walk missed or on a card that can't be read would look absent here and be pulled
        // over without a safety copy.
        if (isWhole) stores.dropQuestions(pkg, scanned.settled.leftOut)
        val twoWay = runner.twoWay?.takeIf { pulls && isWhole }
        val result =
            if (twoWay != null && deviceId != null) {
                val pass = stores.passOver(run, place.over(run, access), twoWay)
                val input =
                    TwoWayInput(pass, scanned.targets, plan, snapshot) {
                        cards.forget()
                        place.lookAgain(folders, access, pkg).let { it to scan.plan(it, pkg).plan }
                    }
                TwoWaySync(stores.records, twoWay, runner.sameGames).run(input, runner.backup, deviceId)
            } else {
                stores.backUpOnly(run, plan, scanned.targets, runner, pulls)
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
        val told =
            notes + stores.records.read().heldNotes(scanned, definitions) + run.unreadNotes(snapshot.files) +
                listOfNotNull(result.fallback)
        return SyncResult.Ran(outcome, needs, result.pulled, result.deferred, told.joinToString(" ").ifEmpty { null })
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
     * time which games RomM has saves of. When RomM fails, the last copy stays. If the games must be read [afresh],
     * the last copy is no use.
     */
    private suspend fun refresh(
        definition: EmulatorDefinition,
        pkg: String,
        afresh: Boolean = false,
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
            when {
                afresh -> 0
                matched.anyMissing(definition, pkg, catalog.cached()) -> SOON_MS
                else -> DAY_MS
            },
            needed = definition.platforms.toSet(),
        )
        if (afresh) catalog.reads.failure?.let { throw it }
        catalog.refreshSaved()
    }

    private companion object {
        const val SOON_MS = 15L * 60 * 1000
    }
}

/** Syncs the emulator [at] its root. [cut] holds the folders whose listing stopped short before this. */
private suspend fun EmulatorSync.runIn(
    at: Installed,
    access: SaveRootAccess,
    runner: EmulatorSync.Runners,
    cut: Set<String>,
): SyncResult =
    when (val model = at.definition.saveModel) {
        SaveModel.Plain ->
            backUp(SyncPlace(at.definition, at.root, redirects = at.redirects, cut = cut), at.pkg, access, runner)
        is SaveModel.Grouped -> GroupedRun(this, model, at, access, runner).run(cut)
    }

/** Asked again before each write, as the player can start the emulator meanwhile, or turn it off. */
private fun SyncStores.passOver(
    run: EmulatorRun,
    access: SaveRootAccess,
    twoWay: TwoWay,
) = PullPass(run, access) { settings.read().pullsFor(run.pkg) && !twoWay.running(run.pkg) }

/**
 * Sends what changed, and nothing comes down. In two-way sync ([pulls]) that is as not all was seen. Else this also
 * sends what RomM lost.
 */
private suspend fun SyncStores.backUpOnly(
    run: EmulatorRun,
    plan: BackupPlan,
    targets: List<GameTarget>,
    runner: EmulatorSync.Runners,
    pulls: Boolean,
): TwoWayResult {
    if (pulls) {
        val deviceId = settings.read().signedIn?.deviceId
        val look = deviceId?.let { runner.twoWay?.lastLook(run, targets, it) }
        return TwoWayResult(runner.backup.run(run, plan.unweighed(run, targets, records.read()), look))
    }
    val known = records.read().forPackage(run.pkg)
    val (all, unasked) =
        plan.withLost(runner.twoWay?.source, targets, known, settings.read(), run.definition.layout)
    return TwoWayResult(runner.backup.run(run, all.withoutOld(run, known)), fallback = unasked)
}

internal fun SyncStores.searchFor(
    pkg: String,
    catalog: RommCatalog,
    step: (SyncStep) -> Unit,
) = GameSearch(catalog, settings.read().pullsFor(pkg), step)
