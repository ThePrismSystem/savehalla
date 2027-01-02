package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.UnknownNames
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.SaveModel
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.filesaves.FileSavePlanner
import io.github.theprismsystem.savehalla.core.retroarch.CoreChoice
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.retroarch.CorePlan
import io.github.theprismsystem.savehalla.core.retroarch.RetroArchPlanner
import io.github.theprismsystem.savehalla.core.retroarch.namesakes

/**
 * A per-core emulator, or one that saves beside its games. It is left alone when it syncs with
 * this RomM itself. Otherwise it is synced one group of games sharing a save folder and layout
 * at a time.
 */
internal class GroupedRun(
    private val sync: EmulatorSync,
    private val model: SaveModel.Grouped,
    private val at: Installed,
    private val access: SaveRootAccess,
    private val runner: EmulatorSync.Runners,
) {
    private val definition = at.definition
    private val pkg = at.pkg
    private val root = at.root
    private val stores = sync.stores
    private val catalog = sync.catalog
    private val collector = sync.collector

    private fun isOn() = stores.settings.read().backsUp(pkg)

    /** [cut] holds the folders whose listing stopped short before this. */
    suspend fun run(cut: Set<String>): SyncResult {
        val watch = WalkWatch(access)
        val plan = planWithNewGames(watch)
        val short = cut + watch.cut
        val places = placesOf(plan)
        val groups = plan as? CorePlan.Groups
        val saved = groups?.waiting.orEmpty() + gamesToPull()
        val sharedBefore = if (short.isEmpty()) emptySet() else stores.namesakesIn(pkg)
        stores.records.update { all ->
            val noCore = groups?.noCore.orEmpty().filter { it in saved }
            all.copy(
                ownSync = if (plan == CorePlan.SyncsItself) all.ownSync + pkg else all.ownSync - pkg,
                noCore = all.noCore.filter { it.pkg != pkg }.toSet() + noCore.map { GameKey(pkg, it) },
                leftOut = all.leftOutIn(pkg, groups?.leftOut.orEmpty().filterKeys { it in saved }),
            )
        }
        return when (plan) {
            CorePlan.SyncsItself -> SyncResult.Skipped(SkipReason.SYNCS_ITSELF).also { noteQuestions(emptyMap()) }
            is CorePlan.Groups -> {
                val (all, needsAnswer) =
                    sync.matched.targets(definition, pkg, catalog.cached(), step = runner.backup.step)
                stores.noteWithoutId(pkg, all, places.filter { it.named == null }.mapNotNull { it.group })
                noteQuestions(plan.questions.filterKeys { path -> all.any { it.game.path == path } }, plan.played)
                val moved = places.flatMap { it.redirects.outside(it.root) } + at.redirects.outside(root)
                stores.noteFolders(pkg, places.map(SyncPlace::folder).toSet() + moved + root, runner.stop)
                // Without a playlist that can't be read now, the other game with the same save file is missing.
                val namesakes = plan.namesakes(all) + all.map { it.game.path }.filter { it in sharedBefore }
                stores.noteNamesakes(pkg, namesakes, stores.settings.read().pullsFor(pkg))
                val waits = stores.heldBack(at, all, access, places.flatMap { it.matched(all) }, runner.ages)
                val ready = all.filter { it.game.path !in waits && it.game.path !in namesakes }
                val settled = sync.settleAcross(places, ready, pkg, access)
                val leftOut = settled.leftOut + namesakes
                val isWhole = settled.isSure && short.isEmpty()
                if (isWhole) stores.dropQuestions(pkg, leftOut)
                val held = if (isWhole) emptySet() else settled.byAbsence
                val results = mutableListOf<SyncResult.Ran>()
                val waiting = places.map { it.copy(leftOut = leftOut + held, cut = short, held = waits) }.iterator()
                // A core that stops (signed out, retry, a question) stops the rest, which would only hear the same.
                while (waiting.hasNext() && isOn() && results.all { it.outcome is BackupOutcome.Done }) {
                    results += waiting.next().let { sync.backUp(it, pkg, it.reach(access), runner) }
                }
                stores.records.update { it.copy(saveRoots = it.saveRoots + (pkg to root)) }
                val ran = SyncResult.merge(results, needsAnswer + settled.ask + results.flatMap { it.needsAnswer })
                listOfNotNull(
                    byAbsenceNote(held),
                    plan.unusable.takeIf { it.isNotEmpty() }?.let(::unusableFoldersNote),
                    plan.missingCards.takeIf { it.isNotEmpty() }?.let(::missingCardsNote),
                    plan.sharedStates.takeIf { it.isNotEmpty() }?.let(::sharedStatesNote),
                ).foldRight(ran) { note, told -> told.telling(note) }
            }
        }
    }

    /** Notes the core [questions] about games in RomM, by path, and the games last [played]. */
    private fun noteQuestions(
        questions: Map<String, List<CoreChoice>>,
        played: List<String> = emptyList(),
    ) = stores.records.update { all ->
        val others = all.coreQuestions.filterKeys { it.pkg != pkg }
        all.copy(
            coreQuestions = others + questions.mapKeys { GameKey(pkg, it.key) },
            lastPlayed = all.lastPlayed + (pkg to played),
        )
    }

    private fun placesOf(plan: CorePlan): List<SyncPlace> =
        (plan as? CorePlan.Groups)?.groups.orEmpty().map(SyncPlace::of)

    /** The plan, made again when the search for the games' saves found some that only RomM has. */
    private suspend fun planWithNewGames(watch: SaveRootAccess): CorePlan {
        val plan = corePlan(stores, model, at, watch, findWaiting = true)
        if (plan !is CorePlan.Groups) return plan
        val before = savedGames()
        findGames(placesOf(plan), plan.waiting, plan.unknown)
        val new = savedGames() - before - plan.waiting
        // The ID of a game can tell that it is of a part, and may have been read only now.
        val again = plan.noCore.any { it in new } || definition.parts.isNotEmpty()
        return if (again) corePlan(stores, model, at, watch, findWaiting = true) else plan
    }

    /** The games with a save here or in RomM. */
    private fun savedGames(): Set<String> =
        stores.library
            .read()
            .games
            .filter { pkg in it.savedIn }
            .map { it.path }
            .toSet()

    /** The games whose save in RomM comes down once their core is known. */
    private fun gamesToPull(): Set<String> = if (stores.settings.read().pullsFor(pkg)) savedGames() else emptySet()

    private suspend fun findGames(
        places: List<SyncPlace>,
        waiting: Set<String>,
        unknown: UnknownNames,
    ) {
        val areas =
            places.map { place ->
                val cards = place.cards(collector)
                place.area(place.look(place.folders(collector), place.reach(access)), collector, cards::ids)
            }
        SavedGames(
            stores,
            sync.scanner.reader,
            definition,
            pkg,
            stores.searchFor(pkg, catalog.cached(), runner.backup.step),
        ).find(areas, waiting, unknown)
    }
}

/** An emulator's package on this device and the save root it uses. */
internal class Installed(
    val definition: EmulatorDefinition,
    val pkg: String,
    val root: String,
    val redirects: Redirects,
)

internal fun EmulatorDefinition.at(
    pkg: String,
    root: String,
    redirects: Redirects,
) = Installed(this, pkg, root, redirects)

/** How an emulator of a grouped [model] groups the games of its platforms. */
internal suspend fun corePlan(
    stores: SyncStores,
    model: SaveModel.Grouped,
    at: Installed,
    access: SaveRootAccess,
    findWaiting: Boolean = false,
): CorePlan {
    val definition = at.definition
    val games =
        stores.library
            .read()
            .games
            .filter(definition::plays)
    val others = definition.outsideParts(games)
    val plan =
        when (model) {
            is SaveModel.FileNamed -> FileSavePlanner(access, definition, at.pkg).plan(others, at.root)
            SaveModel.InParts -> {
                val paths = others.map { it.path }.toSet()
                CorePlan.Groups(
                    listOf(CoreGroup(definition, at.root, null, paths, redirects = at.redirects)),
                    emptySet(),
                )
            }
            SaveModel.PerCore ->
                RetroArchPlanner(
                    access,
                    findWaiting,
                    stores.settings.read().coreAnswers,
                ).plan(definition, at.pkg, at.root, stores.settings.read().serverUrl, others)
        }
    val parts = access.partsOf(definition, at.pkg, at.root, games)
    return if (plan is CorePlan.Groups) plan.copy(groups = plan.groups + parts) else plan
}

/** That the save states of the games with these file [names] don't sync. */
private fun sharedStatesNote(names: Set<String>): String =
    "RetroArch keeps the save states of more than one game in the same files: ${names.sorted().joinToString(", ")}. " +
        "SaveHalla leaves those states alone. To sync them, give each game file a name of its own."
