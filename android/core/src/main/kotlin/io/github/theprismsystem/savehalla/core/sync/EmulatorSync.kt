package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.BackupPlanner
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.CardTitles
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.QuietWaiter
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SaveLocator
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.UnreadableCard
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.IniFile
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.definitions.holds
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.definitions.preferenceValue
import io.github.theprismsystem.savehalla.core.definitions.readOptions
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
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
import java.io.IOException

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
    ) : SyncResult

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
     * walk stopped short gets no glance, since a save it missed would be pulled over.
     */
    suspend fun glance(
        pkg: String,
        access: SaveRootAccess,
    ): List<LaunchGlance> {
        val definition = definitions.forPackage(pkg)?.takeIf { skipReason(pkg, it) == null }
        val root = definition?.let { saveRoot(it, pkg, access) } ?: return emptyList()
        val redirects = access.redirectsFor(definition, pkg, root)
        val routed = redirects.over(access, root)
        val places =
            if (definition.perCore || definition.melonSaves != null) {
                when (val plan = corePlan(stores, definition, pkg, root, routed).second) {
                    CorePlan.SyncsItself -> emptyList()
                    is CorePlan.Groups -> plan.groups.map { Place(it.definition, it.root, it) }
                }
            } else {
                listOf(Place(definition, root, redirects = redirects))
            }
        return places.mapNotNull { glanceOf(it, pkg, routed) }
    }

    private suspend fun glanceOf(
        place: Place,
        pkg: String,
        access: SaveRootAccess,
    ): LaunchGlance? {
        val root = place.root
        val saves = place.definition.copy(states = emptyList())
        val cards = CardReads(collector, saves.layout, root, place.redirects)
        val matched = place.matched(targets(saves, catalog.cached(), hash = false).first)
        val scan = Scan(saves, root, access, matched, place.group?.saveFolder, cards::ids)
        val snapshot =
            snapshot(root, place.group?.let { listOf(it.saveFolder) } ?: collector.subdirs(saves.layout), access)
        // A save the walk missed would be overwritten without a safety copy.
        if (snapshot.truncated) return null
        val (targets, _, plan) = scan.plan(snapshot, pkg)
        val files =
            snapshot.entries
                .filterValues { !it.isDirectory }
                .keys
                .sorted()
        // So would one on a card that can't be read.
        return LaunchGlance(place.runOf(runOf(pkg, place.definition, root, files, access)), targets, plan)
            .takeIf { cards.unreadable.isEmpty() }
    }

    /** The run as sigil needs it: the root's files and the options the definition reads. */
    private suspend fun runOf(
        pkg: String,
        definition: EmulatorDefinition,
        root: String,
        files: List<String>,
        access: SaveRootAccess,
    ): EmulatorRun {
        val optionTexts =
            definition.options
                .map { it.file }
                .distinct()
                .associateWith {
                    access.readText(
                        EmulatorFolders.file(if (it.startsWith("{")) it else "{root}/$it", pkg, root),
                    )
                }
        val profile =
            definition.profileFrom?.let { source ->
                access.readText(EmulatorFolders.file(source.file, pkg, root))?.let(source::read)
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
                access.readText(EmulatorFolders.file(own.file, pkg, root))?.let { preferenceValue(it, own.key) }
            } == "true"
        return EmulatorRun(
            pkg,
            definition,
            root,
            files,
            options,
            profile,
            gameSettings = gameSettings,
            gameFiles = gameFiles,
            ownCards = ownCards,
        )
    }

    /** Where one backup run looks: the emulator, or one of a per-core emulator's [group]s. */
    private class Place(
        val definition: EmulatorDefinition,
        val root: String,
        val group: CoreGroup? = null,
        val redirects: Redirects = Redirects(emptyMap()),
    ) {
        /** The group's games, each with an identity sigil can take. */
        fun matched(all: List<GameTarget>): List<GameTarget> =
            group?.let { core ->
                val platform = definition.platforms.first()
                all.filter { it.game.path in core.paths }.map { it.withStemIdentity(it.game.platform ?: platform) }
            } ?: all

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
            val root = saveRoot(definition, pkg, access)
            val last = stores.records.read().saveRoots[pkg]
            if (root == null && last != null) {
                // An SD card taken out, or a folder gone: say so instead of syncing as if it had no saves.
                throw IOException("Can't find ${definition.name}'s saves. Last time they were in $last")
            }
            if (root == null) {
                SyncResult.Skipped(SkipReason.NO_SAVE_ROOT)
            } else {
                val redirects = access.redirectsFor(definition, pkg, root)
                val routed = redirects.over(access, root)
                EmulatorFolders(stores, scanner).note(definition, pkg, root, routed)
                // Before reading RomM: a save half written by a restore goes back even with RomM down.
                runner.twoWay?.let { it.puller.putBacks.pending(pkg, routed) }
                refresh(definition)
                if (definition.perCore || definition.melonSaves != null) {
                    CoreRun(
                        definition,
                        pkg,
                        root,
                        routed,
                        runner,
                    ).run()
                } else {
                    backUp(Place(definition, root, redirects = redirects), pkg, routed, runner)
                }
            }
        } catch (_: HelperGone) {
            // Whatever was left goes in the next run, once the helper is back.
            SyncResult.Ran(BackupOutcome.Retry(HelperGone.MESSAGE), emptyList())
        } catch (_: RommException.Unauthorized) {
            // RomM refused the token before any upload could, as when reading its games.
            SyncResult.Ran(BackupOutcome.SignedOut, emptyList())
        }

    /** The folder the emulator's own settings name, else the first of the definition's that exists. */
    private suspend fun saveRoot(
        definition: EmulatorDefinition,
        pkg: String,
        access: SaveRootAccess,
    ): String? {
        val named =
            definition.saveRootFrom?.let { source ->
                access
                    .readText(
                        PathTemplate.resolve(source.file, pkg),
                    )?.let(source::rootFrom)
            }
        if (named != null && !access.exists(named)) {
            // A card taken out, or a folder gone: the default folder would hold other saves, or none.
            throw IOException("Can't find ${definition.name}'s saves. Its settings point to $named")
        }
        if (named != null) return named
        val found = definition.saveRoot.map { PathTemplate.resolve(it, pkg) }.filter { access.exists(it) }
        // Dolphin uses its old shared folder only while its own one is empty.
        val used =
            found.takeIf { definition.skipEmptyRoots }?.firstOrNull {
                access.walk(it, 1)?.entries?.isNotEmpty() ==
                    true
            }
        return used ?: found.firstOrNull()
    }

    private suspend fun backUp(
        place: Place,
        pkg: String,
        access: SaveRootAccess,
        runner: Runners,
    ): SyncResult {
        val definition = place.definition
        val root = place.root
        val group = place.group
        val (all, needsAnswer) = targets(definition, catalog.cached())
        val matched = place.matched(all)
        val folders = place.folders(collector)
        val snapshot = QuietWaiter({ snapshot(root, folders, access) }, clock.sleep).await()
        val cards = CardReads(collector, definition.layout, root, place.redirects)
        val scan = Scan(definition, root, access, matched, group?.saveFolder, cards::ids)
        val (targets, located, plan) = scan.plan(snapshot, pkg)
        val files =
            snapshot.entries
                .filterValues { !it.isDirectory }
                .keys
                .sorted()
        val run = place.runOf(runOf(pkg, definition, root, files, access))
        val settings = stores.settings.read()
        val deviceId = settings.signedIn?.deviceId
        val pulls = settings.pullsFor(pkg) && deviceId != null
        // A save the walk missed or on a card that can't be read would look absent here and be pulled
        // over without a safety copy.
        val twoWay = runner.twoWay?.takeIf { pulls && !snapshot.truncated && cards.unreadable.isEmpty() }
        val result =
            if (twoWay != null && deviceId != null) {
                val input =
                    TwoWayInput(PullPass(run, access), targets, located, plan, snapshot) {
                        cards.forget()
                        snapshot(root, folders, access).let { fresh -> fresh to scan.plan(fresh, pkg).third }
                    }
                TwoWaySync(stores.records, twoWay, clock.now).run(input, runner.backup, deviceId)
            } else {
                TwoWayResult(runner.backup.run(run, plan))
            }
        val outcome = result.outcome
        stores.records.update { all ->
            val choices =
                (outcome as? BackupOutcome.NeedsProfile)?.let { all.profileChoices + (pkg to it.profiles) }
                    ?: all.profileChoices
            all.copy(saveRoots = all.saveRoots + (pkg to root), profileChoices = choices)
        }
        val needs = if (group == null) needsAnswer else emptyList()
        val notes =
            listOfNotNull(
                truncatedNote(root, pulls).takeIf { snapshot.truncated },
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
        suspend fun run(): SyncResult {
            val (games, plan) = corePlan(stores, definition, pkg, root, access)
            stores.records.update { all ->
                val noCore = (plan as? CorePlan.Groups)?.noCore.orEmpty()
                all.copy(
                    ownSync = if (plan == CorePlan.SyncsItself) all.ownSync + pkg else all.ownSync - pkg,
                    noCore = all.noCore - games.map { it.path }.toSet() + noCore,
                )
            }
            return when (plan) {
                CorePlan.SyncsItself -> SyncResult.Skipped(SkipReason.SYNCS_ITSELF)
                is CorePlan.Groups -> {
                    val needsAnswer = targets(definition, catalog.cached()).second
                    val results = mutableListOf<SyncResult>()
                    val groups = plan.groups.iterator()
                    // A core that stops (signed out, retry, a question) stops the rest, which would only hear the same.
                    while (groups.hasNext() &&
                        results.none { it is SyncResult.Ran && it.outcome !is BackupOutcome.Done }
                    ) {
                        val group = groups.next()
                        results += backUp(Place(group.definition, group.root, group), pkg, access, runner)
                    }
                    stores.records.update { it.copy(saveRoots = it.saveRoots + (pkg to root)) }
                    SyncResult.merge(results.filterIsInstance<SyncResult.Ran>(), needsAnswer)
                }
            }
        }
    }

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
        ): Triple<List<GameTarget>, Map<String, List<String>>, BackupPlan> {
            val files =
                snapshot.entries
                    .filterValues { !it.isDirectory }
                    .keys
                    .sorted()
            // A game whose half-restored save is still waiting for its safety copy is left alone.
            val records = stores.records.read()
            val ready = matched.filter { records.game(pkg, it.game.path)?.pendingPutBack == null }
            val targets =
                if (definition.cardsNamedByTitle) {
                    ready.map { target ->
                        CardTitles.contentPathFor(target, cardIds, files)?.let { target.copy(contentPath = it) }
                            ?: target
                    }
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
            return Triple(targets, located, plan)
        }
    }

    /** Rescans the game folders and rereads RomM's games when a day has passed; RomM failing keeps the last copy. */
    private suspend fun refresh(definition: EmulatorDefinition) {
        val times = stores.times.read()
        val now = clock.now()
        val settings = stores.settings.read()
        if (now - times.libraryMs >= DAY_MS) {
            val folders = (settings.gameFolders + settings.emulatorFolders.values.flatten()).distinct()
            val scanned = scanner.scan(folders.map(::File), stores.library.read())
            stores.library.update { scanned.keepingChangesIn(it) }
            // A folder that couldn't be read is scanned again next sync, not a day later.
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
                (result as? MatchResult.Matched)?.let { GameTarget(game, it.rom.id, game.path) }
            }
        return targets to results.filter { it.second is MatchResult.Several }.map { it.first.path }
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

/** The games of [definition]'s platforms and how a per-core or melonDS emulator groups them. */
private suspend fun corePlan(
    stores: SyncStores,
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
    access: SaveRootAccess,
): Pair<List<LocalGame>, CorePlan> {
    val games =
        stores.library
            .read()
            .games
            .filter(definition::plays)
    val saves = definition.melonSaves
    val plan =
        if (saves != null) {
            MelonPlanner.plan(definition, access.readText(PathTemplate.resolve(saves.file, pkg)), games)
        } else {
            RetroArchPlanner(access).plan(definition, pkg, root, stores.settings.read().serverUrl, games)
        }
    return games to plan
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

/** Which memory cards held up a run; [pulls] adds that two-way sync waits. */
private fun unreadableCardsNote(
    cards: Map<String, String>,
    pulls: Boolean,
): String {
    val named = cards.entries.joinToString(", ") { (path, reason) -> "$path ($reason)" }
    val note = "SaveHalla can't read the memory card $named, so the saves on it aren't backed up"
    return if (pulls) "$note, and two-way sync waits until it can read it." else "$note."
}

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
    return SaveSnapshot(entries.associateBy { it.path }, truncated)
}

private const val MAX_DEPTH = 12
