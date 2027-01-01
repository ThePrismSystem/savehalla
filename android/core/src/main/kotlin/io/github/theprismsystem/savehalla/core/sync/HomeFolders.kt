package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GameHome
import io.github.theprismsystem.savehalla.core.definitions.GameHomes
import io.github.theprismsystem.savehalla.core.definitions.GamePart
import io.github.theprismsystem.savehalla.core.definitions.GamePath
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.expected
import io.github.theprismsystem.savehalla.core.definitions.partsOf

/** Where the saves of each game that the app has set up are, also those that aren't there yet. */
internal suspend fun SaveRootAccess.homePlaces(
    homes: GameHomes?,
    file: (String) -> String,
    read: suspend (String) -> String?,
): Map<String, String> {
    val found = homes?.at.orEmpty().flatMap { home -> volumesOf(home).flatMap { foldersOf(it, file, read) } }
    val places =
        found.flatMap { (parts, folder) ->
            homes?.places.orEmpty().mapNotNull { place ->
                val real = GamePath(place.path).of(parts)
                GamePath(place.at).of(parts)?.let { at -> real?.let { at to "$folder/$it" } }
            }
        }
    return places.reversed().toMap()
}

/** [home] on each storage volume, when it can be on any. */
private suspend fun SaveRootAccess.volumesOf(home: GameHome): List<GameHome> =
    if (VOLUME !in home.marker) {
        listOf(home)
    } else {
        (listOf(PathTemplate.SHARED) + cards()).map {
            home.copy(marker = home.marker.replace(VOLUME, it), path = home.path.replace(VOLUME, it))
        }
    }

/** The games that have [home], each with the parts that its path tells of it. */
private suspend fun SaveRootAccess.foldersOf(
    home: GameHome,
    file: (String) -> String,
    read: suspend (String) -> String?,
): List<Pair<Map<GamePart, String>, String>> {
    val named =
        home.from?.let { from ->
            read(from.file)?.let { from.rootFrom(it, file(from.file).substringBeforeLast('/')) }
        }
    val marker = GamePath(named ?: file(home.marker))
    val path = GamePath(named ?: file(home.path))
    val there =
        if (marker.fixed == (named ?: file(home.marker))) {
            listOf(marker.fixed).filter { exists(it) }
        } else {
            walk(marker.fixed, marker.depth)?.entries.orEmpty().map { "${marker.fixed}/${it.path}" }
        }
    val own = home.saveId?.let { mapOf(GamePart.SAVE_ID to it) }.orEmpty()
    return there.mapNotNull(marker::match).mapNotNull { found ->
        val parts = found[GamePart.TITLE_ID]?.let(::partsOf).orEmpty() + found + own
        path.of(parts)?.let { parts to it }
    }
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

private const val VOLUME = "{volume}"
