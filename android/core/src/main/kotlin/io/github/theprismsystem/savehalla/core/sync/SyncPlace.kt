package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.DiscSets
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SwitchFolders
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.retroarch.inFolder
import io.github.theprismsystem.savehalla.core.retroarch.withStemIdentity

/**
 * Where one backup run looks: the emulator, or one of a per-core emulator's [group]s. [leftOut] are
 * games there that don't sync, by path, and [cut] the folders whose listing stopped short while the place
 * was worked out.
 */
internal data class SyncPlace(
    val definition: EmulatorDefinition,
    val root: String,
    val group: CoreGroup? = null,
    val redirects: Redirects = Redirects(emptyMap()),
    val leftOut: Set<String> = emptySet(),
    val cut: Set<String> = emptySet(),
    /** The games that [heldBack] gives, when it was asked for the whole emulator. */
    val held: Set<String>? = null,
) {
    /** The folder of saves named after the games' files, for a group that has one. */
    val named = group?.saveFolder

    /** The folder that has all of its saves. */
    val folder = if (named.isNullOrEmpty()) root else "$root/$named"

    /** [access] with the folders that this place has somewhere else. */
    fun reach(access: SaveRootAccess): SaveRootAccess = group?.redirects?.over(access, root) ?: access

    /** What is in [folders] now, and directly in the root unless that is only what a group's folders share. */
    suspend fun look(
        folders: List<String>,
        access: SaveRootAccess,
    ): SaveSnapshot = snapshot(root, folders, access, withRoot = named == null)

    /** The group's games, each with an identity sigil can take, and the discs of a set as one. */
    fun matched(all: List<GameTarget>): List<GameTarget> =
        DiscSets.join(
            group?.takeIf { named != null }?.let { core ->
                val platform = definition.platforms.first()
                all
                    .filter { it.game.path in core.paths && it.game.path !in leftOut }
                    .map { it.copy(contentPath = core.contents[it.game.path] ?: it.contentPath) }
                    .map { it.withStemIdentity(it.game.platform ?: platform) }
            } ?: definition.withHome(all.filter(::isHere), redirects.folders),
        )

    /** The cards of this place, as [collector] reads them. */
    fun cards(collector: SaveCollector) = CardReads(collector, definition.layout, root, redirects)

    private fun isHere(target: GameTarget) =
        group == null || target.game.path in group.paths && target.game.path !in leftOut

    /** As [matched], without the games whose save folder holds more, as with those [inUse]. Theirs come by path. */
    fun withoutShared(
        all: List<GameTarget>,
        snapshot: SaveSnapshot,
        inUse: Set<String>,
    ): Pair<List<GameTarget>, Map<String, String>> {
        val games = matched(all)
        if (definition.layout != SwitchFolders.LAYOUT) return games to emptyMap()
        val shared = SwitchFolders.shared(games, snapshot, redirects.folders, root, inUse)
        return games.filter { it.game.path !in shared } to shared
    }

    /**
     * [run] as sigil sees this place: inside the group's folder, or with the emulator's redirects and the places
     * of [games]. A save that comes down for a game without one goes there. Each place is looked at through the
     * helper, so a walk uses only those of saves that exist.
     */
    fun runOf(
        run: EmulatorRun,
        games: List<GameTarget>,
    ): EmulatorRun {
        val own = run.copy(options = run.options + group?.options.orEmpty(), standsIn = group?.standsIn == true)
        return named?.let(own::inFolder)
            ?: own.copy(
                redirects = redirects.withGames(definition, run.pkg, root, games.map { it.game }).folders,
            )
    }

    /** [access], which has this place's redirects, with those that only [run] has. */
    fun over(
        run: EmulatorRun,
        access: SaveRootAccess,
    ): SaveRootAccess = if (run.redirects == redirects.folders) access else Redirects(run.redirects).over(access, root)

    fun area(
        snapshot: SaveSnapshot,
        collector: SaveCollector,
        cardIds: (String) -> List<String>,
    ): SaveArea =
        group?.takeIf { named != null }?.let { SaveArea.ByName(it, snapshot, cardIds) }
            ?: SaveArea.ById(definition, snapshot, collector.subdirs(definition.layout), cardIds)

    fun folders(collector: SaveCollector): List<String> {
        val saves = named?.let(::listOf) ?: collector.subdirs(definition.layout)
        // The files directly in the root are listed anyway.
        return (saves + definition.states.map { it.folder }.filter { it.isNotEmpty() }).distinct()
    }

    companion object {
        fun of(group: CoreGroup) = SyncPlace(group.definition, group.root, group, group.redirects)
    }
}

/** As [SyncPlace.look], after saves came down: one that was the first of its game has a place since then. */
internal suspend fun SyncPlace.lookAgain(
    folders: List<String>,
    access: SaveRootAccess,
    pkg: String,
): SaveSnapshot = look(folders, access.withNewPlaces(definition, pkg, root))

internal fun SyncPlace.at(pkg: String) = definition.at(pkg, root, redirects)
