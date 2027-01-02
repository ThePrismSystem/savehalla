package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GameMove
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.SaveName
import io.github.theprismsystem.savehalla.core.definitions.gameFolders
import io.github.theprismsystem.savehalla.core.definitions.gameMoves
import io.github.theprismsystem.savehalla.core.definitions.gameOptions
import io.github.theprismsystem.savehalla.core.definitions.gameRedirects
import io.github.theprismsystem.savehalla.core.definitions.ofGame
import io.github.theprismsystem.savehalla.core.definitions.preferredOptions
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.Redirects
import io.github.theprismsystem.savehalla.core.sync.movedFor

/** The emulator whose saves are backed up, by its package [pkg], with its save root as read for this run. */
data class EmulatorRun(
    val pkg: String,
    val definition: EmulatorDefinition,
    val saveRoot: String,
    /** The files there, and the empty folders, which end in "/". */
    val listing: List<String>,
    val options: Map<String, String>,
    /** The profile the emulator's own settings name, used until the player chooses one. */
    val profile: String? = null,
    /** The folder sigil reads the saves from: the save root, or a core's folder below it. */
    val sigilRoot: String = saveRoot,
    /** Whether the storage of the memory cards takes two names that differ only in letter case for one file. */
    val foldsCase: Boolean = false,
    /** Folders below the save root the emulator keeps elsewhere, as `Redirects` holds them. */
    val redirects: Map<String, String> = emptyMap(),
    /** The definition's per-game settings files, name to text. */
    val gameSettings: Map<String, String> = emptyMap(),
    /** The files games' own settings point to that are there, each as [GameMove.below] names it. */
    val gameFiles: Set<String> = emptySet(),
    /** Whether the preference that turns on the definition's [EmulatorDefinition.ownCards] is on. */
    val ownCards: Boolean = false,
    /** The settings files the emulator ships for these games, name to text. */
    val shippedSettings: Map<String, String> = emptyMap(),
    /** The games' own settings kept as preferences, by serial. */
    val gamePreferences: Map<String, String> = emptyMap(),
    /** The emulator uses this folder for states only while it can't use the one set. What is there may be old. */
    val standsIn: Boolean = false,
) {
    /** The folder that really holds the state at [path] below the save root. */
    fun stateFolder(path: String): String = realPath("$saveRoot/$path").substringBeforeLast('/')

    /** Whether the state at [path] is in another folder than the one [known] tells of. It can be much older. */
    fun isElsewhere(
        path: String,
        known: StateRecord,
    ): Boolean = known.folder?.let { it != stateFolder(path) } ?: standsIn

    /** [options], changed by [game]'s own settings, and its own card when it plays one. */
    fun optionsFor(game: GameIdentity): Map<String, String> {
        val options =
            definition.withCards(
                options + definition.gameOptions(shippedSettings, game) + definition.gameOptions(gameSettings, game) +
                    definition.preferredOptions(gamePreferences, game),
            )
        val own = definition.ownCards?.takeIf { ownCards && game.titleId.isNotBlank() }
        val slot = own?.let { options[it.option] }
        return if (own != null && (slot == null || slot.equals(own.defaultCard, ignoreCase = true))) {
            options + (own.option to own.card.replace("{serial}", game.titleId))
        } else {
            options
        }.let(cards::named)
    }

    private val cards by lazy { ListedCards(listing, foldsCase) }

    /**
     * [redirects], with the places of [game]'s own saves, which win over those of a game with the same extra data, and
     * the files its own settings point elsewhere.
     */
    fun redirectsFor(game: GameIdentity): Map<String, String> {
        val places = definition.saveFolders?.places.orEmpty()
        return redirects + places.ofGame(game.titleId) { PathTemplate.resolve(it, pkg, root = saveRoot) } +
            definition.gameRedirects(gameSettings, game) { redirects[it] ?: "$saveRoot/$it" } +
            definition.gameFolders(gameSettings, game)
    }

    /**
     * The folders that really hold [target]'s save files at [paths] below the save root. When none is
     * the same as before, the emulator now uses another folder, whose save can be an old one.
     */
    fun foldersOf(
        target: GameTarget,
        paths: Set<String>,
    ): Set<String> {
        val moved = movedFor(target)
        return paths
            .map { path ->
                moved.folderOf(path) ?: if ("$saveRoot/$path".startsWith("$sigilRoot/")) sigilRoot else saveRoot
            }.toSet()
    }

    /** Where [target]'s files at [paths] below the save root are: each folder's one file, or what holds its files. */
    fun placesOf(
        target: GameTarget,
        paths: Set<String>,
    ): List<String> {
        val moved = movedFor(target)
        return paths
            .groupBy { moved.folderOf(it) }
            .values
            .sortedByDescending { it.size }
            .map { files ->
                val real = files.map { moved.real(saveRoot, it).split('/') }
                real
                    .reduce { a, b -> a.zip(b).takeWhile { (x, y) -> x == y }.map { it.first } }
                    .joinToString("/")
            }
    }

    /** Where the file at [path], a full path as the layout has it, really is. */
    fun realPath(path: String): String = Redirects(redirects).realOf(path)

    /**
     * The path to reach the file sigil writes at [path] for [game] by, over this run's [redirects]. A
     * file the game's own settings point elsewhere has its real path, since the run's redirects name
     * another file.
     */
    fun pathFor(
        path: String,
        game: GameIdentity,
    ): String = Redirects(redirectsFor(game)).realOf(path).takeIf { it != realPath(path) } ?: path

    private fun Redirects.realOf(path: String): String =
        path.removePrefix("$saveRoot/").takeIf { it != path }?.let { real(saveRoot, it) } ?: path

    /**
     * [listing], as sigil sees it for [game]. Each file that the game's own settings point
     * elsewhere is listed while that file is there, and left out while it isn't. So sigil neither
     * misses the game's card nor reads another. The empty folders are for the platforms whose saves
     * are folders. The save of another maker's game with the same ID is left out, as sigil would take it for this
     * game's and remove it in a restore.
     */
    fun listingFor(game: GameIdentity): List<String> {
        val files = if (game.platform in FOLDER_SAVES) listing else listing.filterNot { it.endsWith("/") }
        val listing = withOwnFolders(cards.withFixedNames(files), game).filterNot(game::isOfOtherMaker)
        val own = definition.gameMoves(gameSettings, game)
        if (own.isEmpty()) return listing
        val (present, absent) = own.entries.partition { (move, value) -> move.below(saveRoot, value) in gameFiles }
        val gone = absent.map { it.key.file }.toSet()
        return listing.filterNot { it in gone } + present.map { it.key.file }.filterNot { it in listing }
    }
}

/** [files], with what is in the folders of [game]'s own in the places of the layout's. */
private fun EmulatorRun.withOwnFolders(
    files: List<String>,
    game: GameIdentity,
): List<String> =
    definition.gameFolders(gameSettings, game).entries.fold(files) { all, (at, folder) ->
        val listed = redirects.filterValues { it == folder }.keys.firstOrNull { it != at }
        val own = files.filter { listed != null && it.startsWith("$listed/") }.map { it.removePrefix(listed.orEmpty()) }
        all.filterNot { it.startsWith("$at/") } + own.map { "$at$it" }
    }

/**
 * The platforms whose saves sigil carries as folders, empty ones included (argosy-sigil's docs/sync.md,
 * "What syncs").
 */
internal val FOLDER_SAVES = setOf("switch", "wiiu", "psvita", "ps3", "psp", "wii", "3ds", "xbox360")

/**
 * What sigil needs to collect or restore the save of [target], which [identity] names. [profiles]
 * are the player's choices, and [claimed] the saves on a shared card they gave the game.
 */
fun EmulatorRun.collectRequest(
    target: GameTarget,
    identity: GameIdentity,
    profiles: Map<String, String>,
    state: ByteArray?,
    claimed: List<String>,
): CollectRequest {
    val n64 = target.game.n64.takeIf { definition.fileSaves?.name == SaveName.N64_HASH }
    val listing = listingFor(identity)
    return CollectRequest(
        identity,
        definition.layout,
        target.contentPath,
        sigilRoot,
        n64?.let { listing.map(it::forSigil) } ?: listing,
        optionsFor(identity),
        profiles[pkg] ?: profile,
        state,
        redirectsFor(identity),
        target.discIds,
        claimed,
        n64,
    )
}

/** As the other [collectRequest], with what [records] hold of the save. */
fun EmulatorRun.collectRequest(
    target: GameTarget,
    identity: GameIdentity,
    profiles: Map<String, String>,
    records: SyncRecords,
): CollectRequest {
    val state = records.sigilStateFor(pkg, identity, definition.layout)
    val claimed = records.claimedBy(pkg, definition.layout, target.game.path)
    return collectRequest(target, identity, profiles, state, claimed)
}
