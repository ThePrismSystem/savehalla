package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GameHome
import io.github.theprismsystem.savehalla.core.definitions.GameHomes
import io.github.theprismsystem.savehalla.core.definitions.GamePart
import io.github.theprismsystem.savehalla.core.definitions.GamePath
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.partsOf

/** Finds the folders of the games that the app of [definition] has set up. [read] gives a settings file's text. */
internal class HomeFolders(
    private val access: SaveRootAccess,
    private val definition: EmulatorDefinition,
    private val file: (String) -> String,
    private val read: suspend (String) -> String?,
) {
    private class Found(
        val parts: Map<GamePart, String>,
        val folder: String,
        val isOld: Boolean,
    )

    private val homes = definition.saveFolders?.homes ?: GameHomes(emptyList(), emptyList())

    /** Where the saves of each game are, also those that aren't there yet. */
    suspend fun places(): Map<String, String> {
        val all = all()
        val unsure = if (isOrderKnown) emptySet() else inSeveral(all).flatten().toSet()
        return all
            .filter { it !in unsure && !it.isOld }
            .reversed()
            .flatMap(::placesOf)
            .toMap()
    }

    /** Which volume an app looks at first is the player's choice there, in a setting that SaveHalla doesn't read. */
    private val isOrderKnown = homes.at.none { VOLUME in it.marker }

    /** The folders of [all] of each game with more than one, the first one that the app uses leading. */
    private fun inSeveral(all: List<Found>): List<List<Found>> =
        all
            .groupBy { placesOf(it).map { (at, _) -> at } }
            // A file or folder of the app that is no game has no places.
            .filterKeys { it.isNotEmpty() }
            .values
            .filter { it.size > 1 }

    /** What to tell the player of the games that don't sync, or that sync from one of several folders. */
    suspend fun notes(): List<String> {
        val all = all()
        val unsure =
            homes.at
                .filter { isUnsure(it) }
                .map { file(it.path) }
        return unsure.map {
            "${definition.name} has more than one save folder for the game in $it. SaveHalla can't tell which one it " +
                "uses, so it leaves that game alone."
        } + listOfNotNull(all.firstOrNull { it.isOld }?.let { oldNote(definition.name, it.folder) }) +
            inSeveral(all).map { found -> twiceNote(definition.name, found.map { it.folder }, isOrderKnown) }
    }

    private suspend fun all(): List<Found> =
        homes.at
            .filterNot { isUnsure(it) }
            .flatMap { home -> volumesOf(ofProfile(home)).flatMap { foldersOf(it) } }

    /** [home] for the profile that the app plays as. */
    private suspend fun ofProfile(home: GameHome): GameHome {
        if (PROFILE !in home.marker) return home
        val profile = definition.profileFrom?.let { from -> read(from.file)?.let(from::value) } ?: homes.profile
        return home.copy(marker = home.marker.replace(PROFILE, profile), path = home.path.replace(PROFILE, profile))
    }

    private fun placesOf(found: Found): List<Pair<String, String>> =
        homes.places.mapNotNull { place ->
            val ends = listOf(place.at, place.path.orEmpty()).mapNotNull { GamePath(it).of(found.parts) }
            if (ends.size == 2) ends[0] to "${found.folder}/${ends[1]}".trimEnd('/') else null
        }

    private suspend fun isUnsure(home: GameHome): Boolean =
        home.unless
            ?.let { access.entriesIn(file(it)) }
            .orEmpty()
            .isNotEmpty()

    /** [home] on each storage volume, when it can be on any. */
    private suspend fun volumesOf(home: GameHome): List<GameHome> =
        if (VOLUME !in home.marker) {
            listOf(home)
        } else {
            (listOf(PathTemplate.SHARED) + access.cards()).map {
                home.copy(
                    marker = home.marker.replace(VOLUME, it),
                    path = home.path.replace(VOLUME, it),
                    older = home.older?.replace(VOLUME, it),
                )
            }
        }

    /** The games that have [home]. */
    private suspend fun foldersOf(home: GameHome): List<Found> {
        val named =
            home.from?.let { from ->
                read(from.file)?.let { from.rootFrom(it, file(from.file).substringBeforeLast('/')) }
            }
        access.requireCards(definition, listOfNotNull(named))
        val path = GamePath(named ?: file(home.path))
        val own = home.saveId?.let { mapOf(GamePart.SAVE_ID to it) }.orEmpty()
        return matching(named ?: file(home.marker)).flatMap { found ->
            val folder = path.of(found) ?: return@flatMap emptyList()
            val old = home.older?.let { GamePath(file(it)).of(found) }
            val isOld = old != null && access.entriesIn(old).isNotEmpty() && !access.exists(folder)
            val games = home.games?.let { matching("$folder/$it") } ?: listOf(found)
            games.map { Found(it[GamePart.TITLE_ID]?.let(::partsOf).orEmpty() + it + own, folder, isOld) }
        }
    }

    /** What each file or folder at the [GamePath] [template] tells of its game. */
    private suspend fun matching(template: String): List<Map<GamePart, String>> {
        val path = GamePath(template)
        val there =
            if (path.fixed == template) {
                listOf(template).filter { access.exists(it) }
            } else {
                access.entriesIn(path.fixed, path.depth).map { "${path.fixed}/${it.path}" }.sorted()
            }
        return there.mapNotNull(path::match)
    }

    private companion object {
        const val VOLUME = "{volume}"
        const val PROFILE = "{profile}"
    }
}

/** That the app [name] has one game in each of [folders], of which it uses the first when the order [isKnown]. */
private fun twiceNote(
    name: String,
    folders: List<String>,
    isKnown: Boolean,
): String =
    "$name has one game in more than one folder. " +
        if (isKnown) {
            "Only the save in ${folders.first()} syncs."
        } else {
            "SaveHalla can't tell which one it uses, so it leaves that game alone until only one is left: " +
                folders.joinToString(", ")
        }

/** That an older version of the app [name] made saves that the app has yet to move to [folder]. */
private fun oldNote(
    name: String,
    folder: String,
): String =
    "$name has saves from an older version, which are not in $folder yet. SaveHalla leaves those games alone. " +
        "Update $name and open it one time."

internal fun SaveRootAccess.homeFolders(
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
): HomeFolders {
    val file = { template: String -> PathTemplate.resolve(template, pkg, root = root) }
    return HomeFolders(this, definition, file) { readSettings(file(it)) }
}

/** The games of [all] that the app plays: all of them, or those with a folder of their own, which [redirects] tell. */
internal fun EmulatorDefinition.withHome(
    all: List<GameTarget>,
    redirects: Map<String, String>,
): List<GameTarget> {
    val homes = saveFolders?.homes ?: return all
    return all.filter { target ->
        target.game.identity?.let { id -> homes.expected(id.titleId, id.saveId).any { it in redirects } } == true
    }
}

/**
 * What to tell the player when games that synced before had their folders on an SD card that isn't in. Throws when
 * a save there is still to be put back: without its folder, that would be forgotten.
 */
internal suspend fun SaveRootAccess.homesOnMissingCard(
    definition: EmulatorDefinition,
    pkg: String,
    records: SyncRecords,
    redirects: Redirects,
): String? {
    if (definition.saveFolders?.homes == null) return null
    val off =
        records.games
            .filterKeys { it.pkg == pkg }
            .filterValues { game -> game.snapshot.keys.none { redirects.folderOf(it) != null } }
            .mapNotNull { (key, game) -> offMissingCard(game.saveFolders.toList())?.let { key to it } }
            .toMap()
    off.entries.firstOrNull { it.key in records.pendingPutBacks }?.let { throw cardOut(definition, it.value) }
    return off.values.firstOrNull()?.let {
        "${definition.name} had saves in $it, on an SD card that isn't in. Those games don't sync until it is."
    }
}
