package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.BackupPlanner
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.CardTitles
import io.github.theprismsystem.savehalla.core.backup.DiscSets
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.QuietWaiter
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SaveLocator
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.UnreadableCard
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.IniFile
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.SaveModel
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.definitions.holds
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.definitions.preferenceValue
import io.github.theprismsystem.savehalla.core.definitions.readOptions
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.LaunchGlances
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.melonds.MelonPlanner
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.retroarch.CorePlan
import io.github.theprismsystem.savehalla.core.retroarch.RetroArchPlanner
import io.github.theprismsystem.savehalla.core.retroarch.inFolder
import io.github.theprismsystem.savehalla.core.retroarch.withStemIdentity
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.serialization.Serializable
import java.io.File

/** Reading and writing an emulator's save root: through the root helper, or directly for shared storage. */
interface SaveRootAccess {
    suspend fun exists(path: String): Boolean

    suspend fun readText(path: String): String?

    /**
     * Entries below [root], relative to it, at most [maxDepth] levels down, and whether the list stops
     * short; null when [root] isn't a folder.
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
}

/** When the game folders were last scanned and RomM's games last read. */
@Serializable
data class RefreshTimes(
    val libraryMs: Long = 0,
    val catalogMs: Long = 0,
)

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
     * [needsAnswer] holds the paths of games that match several RomM games; [pulled] counts what
     * came down from RomM, and [deferred] the games whose newer copy waits for the emulator to close.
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

    data class Skipped(
        val reason: SkipReason,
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
            val fallback = runs.firstNotNullOfOrNull { it.fallback }
            return Ran(outcome, needsAnswer, runs.sumOf { it.pulled }, runs.flatMap { it.deferred }, fallback)
        }
    }
}

enum class SkipReason { NOT_WATCHED, NOT_STARTED, NOT_SUPPORTED, NO_SAVE_ROOT, SYNCS_ITSELF, RUNNING }

/**
 * Backs up one emulator after it closes: finds its save root, refreshes the game list and RomM's
 * games once a day, matches the games, waits until the save root is quiet, then uploads what changed.
 */
class EmulatorSync(
    private val stores: SyncStores,
    private val definitions: List<EmulatorDefinition>,
    private val scanner: LibraryScanner,
    private val catalog: CatalogSync,
    private val collector: SaveCollector,
    private val clock: SyncClock,
) {
    /** Backs up [pkg]; with [twoWay], and two-way sync on, newer saves in RomM come back too. */
    suspend fun sync(
        pkg: String,
        access: SaveRootAccess,
        runner: BackupRunner,
        twoWay: TwoWay? = null,
        unlessRunning: (suspend (String) -> Boolean)? = null,
    ): SyncResult {
        val definition = definitions.forPackage(pkg)
        val skip = skipReason(pkg, definition) ?: SkipReason.RUNNING.takeIf { unlessRunning?.invoke(pkg) == true }
        return if (skip != null) {
            SyncResult.Skipped(skip)
        } else {
            withRoot(checkNotNull(definition), pkg, access, Runners(runner, twoWay))
        }
    }

    /**
     * What the launch check needs, one glance per save folder: the stored library and RomM games, and
     * one walk of the folder. RetroArch and WatermelonDS get one per group of games, as a sync groups
     * them. No refresh, no hashing, no wait for the root to be quiet, and no states. A folder whose
     * walk stopped short, or with a card that can't be read, gets no glance, since a save missed there
     * would be written over without a copy.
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
            if (definition.saveModel != SaveModel.Plain) {
                when (val plan = corePlan(stores, definition, pkg, root, routed)) {
                    CorePlan.SyncsItself -> emptyList()
                    is CorePlan.Groups -> plan.groups.map { Place(it.definition, it.root, it) }
                }
            } else {
                listOf(Place(definition, root, redirects = redirects))
            }
        watch.cut.firstOrNull()?.let { return LaunchGlances(emptyList(), unreadFolder(it)) }
        val all = targets(definition, catalog.cached(), hash = false).first
        val leftOut = settleAcross(places, all, pkg, routed).leftOut
        val problems = mutableListOf<String>()
        val seen =
            places.mapNotNull {
                glanceOf(it, all.filter { game -> game.game.path !in leftOut }, pkg, routed, problems::add)
            }
        return LaunchGlances(seen, problems.firstOrNull())
    }

    /**
     * [OneFilePerRom] over the games of different [places], such as a game set to another core than a hack
     * of it; [Scan] settles those of one place.
     */
    private suspend fun settleAcross(
        places: List<Place>,
        all: List<GameTarget>,
        pkg: String,
        access: SaveRootAccess,
    ): OneFilePerRom.Settled {
        val members = places.map { it to it.matched(all) }
        val times = members.flatMap { (_, games) -> games.map { it.romId }.distinct() }.groupingBy { it }.eachCount()
        val sharing = members.map { (place, games) -> place to games.filter { times.getValue(it.romId) > 1 } }
        val files = HashMap<String, Set<String>>()
        sharing.filter { it.second.isNotEmpty() }.forEach { (place, games) ->
            val cards = CardReads(collector, place.definition.layout, place.root, place.redirects)
            val scan = Scan(place.definition, place.root, access, games, place.group?.saveFolder, cards::ids)
            val (_, plan) = scan.placed(snapshot(place.root, place.folders(collector), access), pkg)
            games.forEach { files[it.game.path] = plan.filesOf(it) }
        }
        return OneFilePerRom.settle(sharing.flatMap { it.second }) { files[it.game.path].orEmpty() }
    }

    private suspend fun glanceOf(
        place: Place,
        all: List<GameTarget>,
        pkg: String,
        access: SaveRootAccess,
        problem: (String) -> Unit,
    ): LaunchGlance? {
        val root = place.root
        val saves = place.definition.copy(states = emptyList())
        val cards = CardReads(collector, saves.layout, root, place.redirects)
        val scan = Scan(saves, root, access, place.matched(all), place.group?.saveFolder, cards::ids)
        val snapshot =
            snapshot(root, place.group?.let { listOf(it.saveFolder) } ?: collector.subdirs(saves.layout), access)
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
            val run = place.runOf(runOf(pkg, place.definition, root, snapshot.listing, watch))
            val cut = watch.cut.firstOrNull()?.also { problem(unreadFolder(it)) }
            if (cut == null) LaunchGlance(run, scanned.targets, scanned.plan) else null
        }
    }

    /**
     * Where one backup run looks: the emulator, or one of a per-core emulator's [group]s. [leftOut] are
     * games there that don't sync, by path, and [cut] the folders whose listing stopped short while the place
     * was worked out.
     */
    private data class Place(
        val definition: EmulatorDefinition,
        val root: String,
        val group: CoreGroup? = null,
        val redirects: Redirects = Redirects(emptyMap()),
        val leftOut: Set<String> = emptySet(),
        val cut: Set<String> = emptySet(),
    ) {
        /** The group's games, each with an identity sigil can take, and the discs of a set as one. */
        fun matched(all: List<GameTarget>): List<GameTarget> =
            DiscSets.join(
                group?.let { core ->
                    val platform = definition.platforms.first()
                    all
                        .filter { it.game.path in core.paths && it.game.path !in leftOut }
                        .map { it.withStemIdentity(it.game.platform ?: platform) }
                } ?: all,
            )

        /** [run] as sigil sees this place: inside the group's folder, or with the emulator's redirects. */
        fun runOf(run: EmulatorRun): EmulatorRun =
            group?.let { run.inFolder(it.saveFolder) } ?: run.copy(redirects = redirects.folders)

        fun folders(collector: SaveCollector): List<String> {
            val saves = group?.let { listOf(it.saveFolder) } ?: collector.subdirs(definition.layout)
            return (saves + definition.states.map { it.folder }).distinct()
        }
    }

    private class Runners(
        val backup: BackupRunner,
        val twoWay: TwoWay?,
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
    ): SyncResult =
        try {
            val root = stores.rootOfRun(definition, pkg, access)
            if (root == null) {
                SyncResult.Skipped(SkipReason.NO_SAVE_ROOT)
            } else {
                val watch = WalkWatch(access)
                val redirects = watch.redirectsFor(definition, pkg, root)
                val routed = redirects.over(access, root)
                EmulatorFolders(stores, scanner).note(definition, pkg, root, redirects.over(watch, root))
                // Before reading RomM: a save half written by a restore goes back even with RomM down.
                // Not under a running emulator, which would write its own over it.
                val closed = runner.twoWay?.takeUnless { it.running(pkg) }
                val lost =
                    closed
                        ?.puller
                        ?.putBacks
                        ?.pending(pkg, routed)
                        .orEmpty()
                refresh(definition)
                val result =
                    if (definition.saveModel != SaveModel.Plain) {
                        CoreRun(definition, pkg, root, routed, runner).run(watch.cut)
                    } else {
                        backUp(Place(definition, root, redirects = redirects, cut = watch.cut), pkg, routed, runner)
                    }
                if (lost.isEmpty() || result !is SyncResult.Ran) result else result.telling(lostCopiesNote(lost))
            }
        } catch (_: HelperUnavailable) {
            // Whatever was left goes in the next run, once the helper is back.
            SyncResult.Ran(BackupOutcome.Retry(HelperGone.MESSAGE), emptyList())
        } catch (_: RommException.Unauthorized) {
            // RomM refused the token before any upload could, as when reading its games.
            SyncResult.Ran(BackupOutcome.SignedOut, emptyList())
        }

    private suspend fun backUp(
        place: Place,
        pkg: String,
        access: SaveRootAccess,
        runner: Runners,
    ): SyncResult.Ran {
        val definition = place.definition
        val root = place.root
        val group = place.group
        val (all, needsAnswer) = targets(definition, catalog.cached())
        val matched = place.matched(all)
        stores.keyStatesByFile(pkg, definition, matched)
        stores.forgetLaterDiscs(pkg, matched)
        if (group == null) stores.noteWithoutId(pkg, all)
        val folders = place.folders(collector)
        val snapshot = QuietWaiter({ snapshot(root, folders, access) }, clock.sleep).await()
        val cards = CardReads(collector, definition.layout, root, place.redirects)
        val scan = Scan(definition, root, access, matched, group?.saveFolder, cards::ids)
        val scanned = scan.plan(snapshot, pkg)
        stores.dropQuestions(pkg, scanned.settled.leftOut)
        val plan = scanned.plan
        stores.forgetGoneStates(pkg, matched, snapshot)
        val watch = WalkWatch(access)
        val run = place.runOf(runOf(pkg, definition, root, snapshot.listing, watch))
        val short = if (snapshot.truncated) root else (place.cut + watch.cut).firstOrNull()
        val settings = stores.settings.read()
        val deviceId = settings.signedIn?.deviceId
        val pulls = settings.pullsFor(pkg) && deviceId != null
        // A save the walk missed or on a card that can't be read would look absent here and be pulled
        // over without a safety copy.
        val twoWay = runner.twoWay?.takeIf { pulls && short == null && cards.unreadable.isEmpty() }
        val result =
            if (twoWay != null && deviceId != null) {
                val input =
                    TwoWayInput(PullPass(run, access) { !twoWay.running(pkg) }, scanned.targets, plan, snapshot) {
                        cards.forget()
                        snapshot(root, folders, access).let { fresh -> fresh to scan.plan(fresh, pkg).plan }
                    }
                TwoWaySync(stores.records, twoWay).run(input, runner.backup, deviceId)
            } else {
                TwoWayResult(runner.backup.run(run, plan))
            }
        val outcome = result.outcome
        stores.records.update { all ->
            all
                .withProfileQuestion(pkg, outcome, settings.profiles[pkg])
                .copy(saveRoots = all.saveRoots + (pkg to root))
        }
        val needs = (if (group == null) needsAnswer else emptyList()) + scanned.settled.ask
        val notes =
            listOfNotNull(
                short?.let { truncatedNote(it, pulls) },
                cards.unreadable.takeIf { it.isNotEmpty() }?.let { unreadableCardsNote(it, pulls) },
            )
        val fallback = notes.takeIf { it.isNotEmpty() }?.joinToString(" ") ?: result.fallback
        return SyncResult.Ran(outcome, needs, result.pulled, result.deferred, fallback)
    }

    /**
     * A per-core emulator, left alone when it syncs with this RomM itself, or one that saves beside its games:
     * synced one group of games sharing a save folder and layout at a time.
     */
    private inner class CoreRun(
        private val definition: EmulatorDefinition,
        private val pkg: String,
        private val root: String,
        private val access: SaveRootAccess,
        private val runner: Runners,
    ) {
        /** [cut] holds the folders whose listing stopped short before this. */
        suspend fun run(cut: Set<String>): SyncResult {
            val watch = WalkWatch(access)
            val plan = corePlan(stores, definition, pkg, root, watch)
            val short = cut + watch.cut
            stores.records.update { all ->
                val noCore = (plan as? CorePlan.Groups)?.noCore.orEmpty()
                all.copy(
                    ownSync = if (plan == CorePlan.SyncsItself) all.ownSync + pkg else all.ownSync - pkg,
                    noCore = all.noCore.filter { it.pkg != pkg }.toSet() + noCore.map { GameKey(pkg, it) },
                    leftOut = all.leftOutIn(pkg, (plan as? CorePlan.Groups)?.leftOut.orEmpty()),
                )
            }
            return when (plan) {
                CorePlan.SyncsItself -> SyncResult.Skipped(SkipReason.SYNCS_ITSELF)
                is CorePlan.Groups -> {
                    val (all, needsAnswer) = targets(definition, catalog.cached())
                    val places = plan.groups.map { Place(it.definition, it.root, it) }
                    val settled = settleAcross(places, all, pkg, access)
                    stores.dropQuestions(pkg, settled.leftOut)
                    val results = mutableListOf<SyncResult.Ran>()
                    val waiting = places.map { it.copy(leftOut = settled.leftOut, cut = short) }.iterator()
                    // A core that stops (signed out, retry, a question) stops the rest, which would only hear the same.
                    while (waiting.hasNext() && results.all { it.outcome is BackupOutcome.Done }) {
                        results += backUp(waiting.next(), pkg, access, runner)
                    }
                    stores.records.update { it.copy(saveRoots = it.saveRoots + (pkg to root)) }
                    SyncResult.merge(results, needsAnswer + settled.ask + results.flatMap { it.needsAnswer })
                }
            }
        }
    }

    /** The games that sync, the plan for them, and what became of those sharing a RomM game. */
    private class Scanned(
        val targets: List<GameTarget>,
        val plan: BackupPlan,
        val settled: OneFilePerRom.Settled,
    )

    /** Places the matched games' saves in a snapshot of the save root and plans their backup. */
    private inner class Scan(
        private val definition: EmulatorDefinition,
        private val root: String,
        private val access: SaveRootAccess,
        private val matched: List<GameTarget>,
        private val stemFolder: String? = null,
        private val cardIds: (String) -> List<String>,
    ) {
        suspend fun plan(
            snapshot: SaveSnapshot,
            pkg: String,
        ): Scanned {
            val (targets, plan) = placed(snapshot, pkg)
            val settled = OneFilePerRom.settle(targets, plan::filesOf)
            return Scanned(
                targets.filter { it.game.path !in settled.leftOut },
                plan.without(settled.leftOut),
                settled,
            )
        }

        /** The plan for every game, those sharing a RomM game included. */
        suspend fun placed(
            snapshot: SaveSnapshot,
            pkg: String,
        ): Pair<List<GameTarget>, BackupPlan> {
            val files = snapshot.files
            // A game whose half-restored save is still waiting for its safety copy is left alone.
            val records = stores.records.read()
            val ready = matched.filter { GameKey(pkg, it.game.path) !in records.pendingPutBacks }
            val targets =
                if (definition.cardsNamedByTitle) {
                    ready.map { target ->
                        CardTitles.contentPathFor(target, cardIds, files)?.let { target.copy(contentPath = it) }
                            ?: target
                    }
                } else if (stemFolder != null) {
                    ready.map { SaveLocator.byPlayedDisc(it, snapshot, stemFolder) }
                } else {
                    ready
                }
            // State files carry the game's ID in their names too; they upload as states, not through sigil.
            val saves =
                SaveSnapshot(
                    snapshot.entries.filterKeys { path -> definition.states.none { it.holds(path, stemFolder) } },
                )
            val located =
                stemFolder?.let { SaveLocator.locateByStem(targets, saves, it) }
                    ?: SaveLocator.locate(targets, saves, cardIds)
            val plan =
                BackupPlanner {
                    access.sha256("$root/$it")
                }.plan(definition, targets, located, snapshot, records.forPackage(pkg))
            return targets to plan
        }
    }

    /** Rescans the game folders and rereads RomM's games when a day has passed; RomM failing keeps the last copy. */
    private suspend fun refresh(definition: EmulatorDefinition) {
        val times = stores.times.read()
        val now = clock.now()
        val settings = stores.settings.read()
        val library = stores.library.read()
        // An update may tell games apart the last scan couldn't.
        if (library.isOlderThan(scanner.version) || now - times.libraryMs >= DAY_MS) {
            val folders = (settings.gameFolders + settings.emulatorFolders.values.flatten()).distinct()
            val scanned =
                scanner.scan(folders.map(::File), library) { soFar ->
                    stores.library.update { soFar.keepingChangesIn(it) }
                }
            stores.library.update { scanned.keepingChangesIn(it) }
            // What couldn't be read is scanned again next sync, not a day later.
            if (scanned.unavailable.isEmpty()) stores.times.update { it.copy(libraryMs = now) }
        }
        // Another watched emulator's games missing from the copy don't stop this one's run.
        catalog.upToDate(
            settings.watchedPlatforms(definitions),
            stores.times,
            now,
            DAY_MS,
            needed = definition.platforms.toSet(),
        )
    }

    /**
     * Matched games, and the paths of games that match several RomM games. With [hash], hashes
     * matching needs are read and kept; without, only the stored ones count.
     */
    private fun targets(
        definition: EmulatorDefinition,
        catalog: RommCatalog,
        hash: Boolean = true,
    ): Pair<List<GameTarget>, List<String>> {
        val hashed = HashMap<String, LocalGame>()
        val matcher =
            if (hash) Matcher { game -> scanner.ensureHashes(game).also { hashed[it.path] = it } } else Matcher { it }
        val answers = stores.answers.read()
        val results =
            stores.library
                .read()
                .games
                .filter(definition::plays)
                .map { it to matcher.match(it, catalog, answers) }
        if (hashed.isNotEmpty()) {
            stores.library.update { index ->
                index.copy(
                    games =
                        index.games.map {
                            hashed[it.path]
                                ?: it
                        },
                )
            }
        }
        val targets =
            results.mapNotNull { (game, result) ->
                (result as? MatchResult.Matched)?.let { GameTarget(game, it.rom.id, game.path, it.by) }
            }
        return targets to results.filter { it.second is MatchResult.Several }.map { it.first.path }
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

/** How a per-core or melonDS emulator groups the games of [definition]'s platforms. */
private suspend fun corePlan(
    stores: SyncStores,
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
    access: SaveRootAccess,
): CorePlan {
    val games =
        stores.library
            .read()
            .games
            .filter(definition::plays)
    val model = definition.saveModel
    return if (model is SaveModel.Melon) {
        MelonPlanner.plan(definition, access.readSettings(PathTemplate.resolve(model.keys.file, pkg)), games)
    } else {
        RetroArchPlanner(access).plan(definition, pkg, root, stores.settings.read().serverUrl, games)
    }
}

/**
 * The memory cards a run read, each once. A card that won't read until it changes, such as a damaged one,
 * counts as holding no games and goes in [unreadable], by its path below the root, with sigil's reason.
 * Each is read where it really is, since [redirects] can move a card or its folder out of the root.
 */
private class CardReads(
    private val collector: SaveCollector,
    private val layout: String,
    private val root: String,
    private val redirects: Redirects,
) {
    private val read = HashMap<String, List<String>>()
    val unreadable = sortedMapOf<String, String>()

    fun ids(path: String): List<String> =
        read.getOrPut(path) {
            try {
                collector.cardIds(layout, root, redirects.real(root, path))
            } catch (e: UnreadableCard) {
                unreadable[path] = e.reason
                emptyList()
            }
        }

    /** Reads every card again, for a plan made from a fresh walk. */
    fun forget() {
        read.clear()
        unreadable.clear()
    }
}

/** Every save and state file [target] has in this plan. */
private fun BackupPlan.filesOf(target: GameTarget): Set<String> =
    entries[target.game.path].orEmpty().keys + stateFiles[target.game.path].orEmpty().keys

/** What to say of [games] whose restore stopped partway and whose safety copy can't be used any more. */
private fun lostCopiesNote(games: List<String>): String =
    "A restore of ${games.joinToString(", ", transform = ::stemOf)} stopped partway, and the copy kept of the " +
        "save from before it is gone. Check that save, and restore an older version if it's damaged."

/** Which memory cards held up a run;[pulls] adds that two-way sync waits. */
private fun unreadableCardsNote(
    cards: Map<String, String>,
    pulls: Boolean,
): String {
    val named = cards.entries.joinToString(", ") { (path, reason) -> "$path ($reason)" }
    val note = "SaveHalla can't read the memory card $named, so the saves on it aren't backed up"
    return if (pulls) "$note, and two-way sync waits until it can read it." else "$note."
}

private fun unreadFolder(folder: String) = "SaveHalla couldn't read every file in $folder."

/** Why some of [root]'s saves may be missing from a run; [pulls] adds that two-way sync waits. */
private fun truncatedNote(
    root: String,
    pulls: Boolean,
): String {
    val note =
        "SaveHalla couldn't read every file in $root. It reads up to 20,000 and skips any it can't open. " +
            "Saves there may not be backed up"
    return if (pulls) "$note, and two-way sync waits until it can read them all." else "$note."
}

/** The files directly in the root and everything under the save and state folders, relative to the root. */
private suspend fun snapshot(
    root: String,
    folders: List<String>,
    access: SaveRootAccess,
): SaveSnapshot {
    val top = access.walk(root, 1)
    val below = folders.map { folder -> folder to access.walk("$root/$folder", MAX_DEPTH) }
    val entries =
        top?.entries.orEmpty().filter { !it.isDirectory } +
            below.flatMap { (folder, walked) -> walked?.entries.orEmpty().map { it.copy(path = "$folder/${it.path}") } }
    val truncated = top?.truncated == true || below.any { (_, walked) -> walked?.truncated == true }
    val empty = below.flatMap { (folder, walked) -> walked?.emptyFolders().orEmpty().map { "$folder/$it" } }.toSet()
    return SaveSnapshot(entries.associateBy { it.path }, truncated, empty)
}

/** The folders with nothing in them; what's in one at [MAX_DEPTH] wasn't looked at. */
private fun Walked.emptyFolders(): List<String> {
    val holding = entries.map { it.path.substringBeforeLast('/', "") }.toSet()
    return entries
        .filter { it.isDirectory && it.path !in holding && it.path.count { c -> c == '/' } < MAX_DEPTH - 1 }
        .map { it.path }
}

private const val MAX_DEPTH = 12

/** The run as sigil needs it: the root's files and the options the definition reads. */
private suspend fun runOf(
    pkg: String,
    definition: EmulatorDefinition,
    root: String,
    listing: List<String>,
    access: SaveRootAccess,
): EmulatorRun {
    val optionTexts =
        definition.options
            .map { it.file }
            .distinct()
            .associateWith {
                access.readSettings(
                    PathTemplate.resolve(if (it.startsWith("{")) it else "{root}/$it", pkg, root = root),
                )
            }
    val profile =
        definition.profileFrom?.let { source ->
            access.readSettings(PathTemplate.resolve(source.file, pkg, root = root))?.let(source::read)
        }
    val gameSettings =
        definition.gameSettings
            ?.folder
            ?.let { folder ->
                access
                    .walk("$root/$folder", 1)
                    ?.entries
                    .orEmpty()
                    .filter { !it.isDirectory && it.path.endsWith(".ini") }
                    .mapNotNull { entry ->
                        access.readText("$root/$folder/${entry.path}")?.let { entry.path to it }
                    }.toMap()
            }.orEmpty()
    val options = definition.readOptions { optionTexts[it] }
    val moves = definition.gameSettings?.moves.orEmpty()
    val gameFiles =
        gameSettings.values
            .map(IniFile::parse)
            .flatMap { ini ->
                moves.mapNotNull { move -> ini[move.section]?.get(move.key)?.let { move.below(root, it) } }
            }.distinct()
            .filter { access.exists(it) }
            .toSet()
    val ownCards =
        definition.ownCards?.let { own ->
            access.readSettings(PathTemplate.resolve(own.file, pkg, root = root))?.let { preferenceValue(it, own.key) }
        } == "true"
    return EmulatorRun(
        pkg,
        definition,
        root,
        listing,
        options,
        profile,
        gameSettings = gameSettings,
        gameFiles = gameFiles,
        ownCards = ownCards,
    )
}
