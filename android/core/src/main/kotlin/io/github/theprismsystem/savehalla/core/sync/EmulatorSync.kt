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
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.readOptions
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.serialization.Serializable
import java.io.File

/** Reading and writing an emulator's save root: through the root helper, or directly for shared storage. */
interface SaveRootAccess {
    suspend fun exists(path: String): Boolean

    suspend fun readText(path: String): String?

    /** Entries below [root], relative to it, at most [maxDepth] levels down; null when [root] isn't a folder. */
    suspend fun walk(
        root: String,
        maxDepth: Int,
    ): List<FileEntry>?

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
    ) : SyncResult

    data class Skipped(
        val reason: SkipReason,
    ) : SyncResult
}

enum class SkipReason { NOT_WATCHED, NOT_STARTED, NOT_SUPPORTED, NO_SAVE_ROOT }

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
    ): SyncResult {
        val definition = definitions.firstOrNull { pkg in it.packages }
        val skip = skipReason(pkg, definition)
        return if (skip != null) {
            SyncResult.Skipped(skip)
        } else {
            withRoot(checkNotNull(definition), pkg, access, Runners(runner, twoWay))
        }
    }

    /**
     * What the launch check needs: the stored library and RomM games, and one walk of the save root.
     * No refresh, no hashing, no wait for the root to be quiet, and no states.
     */
    suspend fun glance(
        pkg: String,
        access: SaveRootAccess,
    ): LaunchGlance? {
        val definition = definitions.firstOrNull { pkg in it.packages }?.takeIf { skipReason(pkg, it) == null }
        val root = definition?.let { saveRoot(it, pkg, access) }
        return root?.let {
            val saves = checkNotNull(definition).copy(states = emptyList())
            val cards = HashMap<String, List<String>>()
            val matched = targets(saves, catalog.cached(), hash = false).first
            val scan =
                Scan(saves, root, access, matched) { path ->
                    cards.getOrPut(path) {
                        collector.cardIds(saves.layout, root, "$root/$path")
                    }
                }
            val snapshot = snapshot(root, collector.subdirs(saves.layout), access)
            val (targets, _, plan) = scan.plan(snapshot)
            val files =
                snapshot.entries
                    .filterValues { !it.isDirectory }
                    .keys
                    .sorted()
            LaunchGlance(runOf(pkg, definition, root, files, access), targets, plan)
        }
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
                .associateWith { access.readText("$root/$it") }
        return EmulatorRun(pkg, definition, root, files, definition.readOptions { optionTexts[it] })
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
            if (root ==
                null
            ) {
                SyncResult.Skipped(SkipReason.NO_SAVE_ROOT)
            } else {
                backUp(definition, pkg, root, access, runner)
            }
        } catch (_: HelperGone) {
            // Whatever was left goes in the next run, once the helper is back.
            SyncResult.Ran(BackupOutcome.Retry(HelperGone.MESSAGE), emptyList())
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
                    )?.let(source::read)
                    ?.let { DocumentTree.toPath(it) }
            }
        return (
            listOfNotNull(named) +
                definition.saveRoot.map {
                    PathTemplate.resolve(it, pkg)
                }
        ).firstOrNull { access.exists(it) }
    }

    private suspend fun backUp(
        definition: EmulatorDefinition,
        pkg: String,
        root: String,
        access: SaveRootAccess,
        runner: Runners,
    ): SyncResult {
        noteFolders(definition, pkg, root, access)
        refresh()
        val (matched, needsAnswer) = targets(definition, catalog.cached())
        val folders = (collector.subdirs(definition.layout) + definition.states.map { it.folder }).distinct()
        val snapshot = QuietWaiter({ snapshot(root, folders, access) }, clock.sleep).await()
        val cards = HashMap<String, List<String>>()
        val cardIds = { path: String ->
            cards.getOrPut(path) { collector.cardIds(definition.layout, root, "$root/$path") }
        }
        val scan = Scan(definition, root, access, matched, cardIds)
        val (targets, located, plan) = scan.plan(snapshot)
        val files =
            snapshot.entries
                .filterValues { !it.isDirectory }
                .keys
                .sorted()
        val run = runOf(pkg, definition, root, files, access)
        val settings = stores.settings.read()
        val deviceId = settings.deviceId
        val twoWay = runner.twoWay?.takeIf { settings.pullsFor(pkg) && deviceId != null }
        val result =
            if (twoWay != null && deviceId != null) {
                val input =
                    TwoWayInput(PullPass(run, access), targets, located, plan, snapshot) {
                        cards.clear()
                        snapshot(root, folders, access).let { fresh -> fresh to scan.plan(fresh).third }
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
        return SyncResult.Ran(outcome, needsAnswer, result.pulled, result.deferred)
    }

    /** Places the matched games' saves in a snapshot of the save root and plans their backup. */
    private inner class Scan(
        private val definition: EmulatorDefinition,
        private val root: String,
        private val access: SaveRootAccess,
        private val matched: List<GameTarget>,
        private val cardIds: (String) -> List<String>,
    ) {
        suspend fun plan(snapshot: SaveSnapshot): Triple<List<GameTarget>, Map<String, List<String>>, BackupPlan> {
            val files =
                snapshot.entries
                    .filterValues { !it.isDirectory }
                    .keys
                    .sorted()
            val targets =
                if (definition.cardsNamedByTitle) {
                    matched.map { target ->
                        CardTitles.contentPathFor(target, cardIds, files)?.let { target.copy(contentPath = it) }
                            ?: target
                    }
                } else {
                    matched
                }
            // State files carry the game's ID in their names too; they upload as states, not through sigil.
            val saves =
                SaveSnapshot(
                    snapshot.entries.filterKeys { path ->
                        definition.states.none { path.startsWith("${it.folder}/") }
                    },
                )
            val located = SaveLocator.locate(targets, saves, cardIds)
            val plan =
                BackupPlanner {
                    access.sha256("$root/$it")
                }.plan(definition, targets, located, snapshot, stores.records.read())
            return Triple(targets, located, plan)
        }
    }

    /** Keeps the game folders the emulator's settings name; a change makes the next refresh rescan at once. */
    private suspend fun noteFolders(
        definition: EmulatorDefinition,
        pkg: String,
        root: String,
        access: SaveRootAccess,
    ) {
        val folders =
            definition.gameFolders
                .flatMap { source ->
                    access
                        .readText(
                            PathTemplate.resolve(source.file, pkg).replace("{root}", root),
                        )?.let(source::read)
                        .orEmpty()
                }.distinct()
        if (folders !=
            stores.settings
                .read()
                .emulatorFolders[pkg]
                .orEmpty()
        ) {
            stores.settings.update { it.copy(emulatorFolders = it.emulatorFolders + (pkg to folders)) }
            stores.times.update { it.copy(libraryMs = 0) }
        }
    }

    /** Rescans the game folders and rereads RomM's games when a day has passed; RomM failing keeps the last copy. */
    private suspend fun refresh() {
        val times = stores.times.read()
        val now = clock.now()
        val settings = stores.settings.read()
        if (now - times.libraryMs >= DAY_MS) {
            val folders = (settings.gameFolders + settings.emulatorFolders.values.flatten()).distinct()
            stores.library.write(scanner.scan(folders.map(::File), stores.library.read()))
            stores.times.update { it.copy(libraryMs = now) }
        }
        if (now - times.catalogMs >= DAY_MS) {
            val platforms =
                definitions
                    .filter { definition ->
                        definition.packages.any { it in settings.watched }
                    }.flatMap { it.platforms }
            try {
                catalog.refresh(platforms.toSet())
                stores.times.update { it.copy(catalogMs = now) }
            } catch (_: RommException) {
                // RomM's games from the last refresh stand in until RomM answers again.
            }
        }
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
                .filter { game ->
                    game.platform?.let { platform -> definition.platforms.any { PlatformSlugs.same(it, platform) } } ==
                        true
                }.map { it to matcher.match(it, catalog, answers) }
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

    /** The files directly in the root and everything under the save and state folders, relative to the root. */
    private suspend fun snapshot(
        root: String,
        folders: List<String>,
        access: SaveRootAccess,
    ): SaveSnapshot {
        val top = access.walk(root, 1).orEmpty().filter { !it.isDirectory }
        val below =
            folders.flatMap { folder ->
                access.walk("$root/$folder", MAX_DEPTH).orEmpty().map { it.copy(path = "$folder/${it.path}") }
            }
        return SaveSnapshot((top + below).associateBy { it.path })
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val MAX_DEPTH = 12
    }
}
