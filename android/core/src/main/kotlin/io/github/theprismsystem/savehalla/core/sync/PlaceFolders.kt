package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GamePath
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.Place
import io.github.theprismsystem.savehalla.core.definitions.SaveFolders
import io.github.theprismsystem.savehalla.core.definitions.ofGame
import io.github.theprismsystem.savehalla.core.library.LocalGame

/**
 * These redirects, with the places that [games] have in [definition]'s own folder order. A game without a save gets
 * them too, so a save that comes back to it goes where the emulator looks.
 */
internal fun Redirects.withGames(
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
    games: List<LocalGame>,
): Redirects {
    val places =
        definition.saveFolders
            ?.places
            .orEmpty()
            .filter { it.path != null }
    if (places.isEmpty()) return this
    val titles = games.mapNotNull { it.identity }.filter { it.platform in definition.platforms }.map { it.titleId }
    val own = titles.distinct().map { id -> places.ofGame(id) { PathTemplate.resolve(it, pkg, root = root) } }
    return Redirects(own.fold(emptyMap<String, String>()) { all, game -> all + game } + folders)
}

/** This access, with the places of saves that came down since its redirects were found. */
internal suspend fun SaveRootAccess.withNewPlaces(
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
): SaveRootAccess {
    val places = definition.saveFolders?.places.orEmpty()
    return Redirects(gamePlaces(places) { PathTemplate.resolve(it, pkg, root = root) }).over(this, root)
}

/** What is where a game's own [places] are, by where the layout has it. No other folder is looked through. */
internal suspend fun SaveRootAccess.gamePlaces(
    places: List<Place>,
    file: (String) -> String,
): Map<String, String> {
    val own = places.mapNotNull { place -> place.path?.let { place to GamePath(file(it)) } }
    val found =
        own.map { it.second }.groupBy { it.fixed }.mapValues { (folder, paths) ->
            entriesIn(folder, paths.maxOf { it.depth })
        }
    return own
        .flatMap { (place, path) ->
            found.getValue(path.fixed).map { "${path.fixed}/${it.path}" }.mapNotNull { real ->
                place.placeOf(path, real)?.let { it to real }
            }
        }.toMap()
}

/**
 * The folders that games have of their own, and those that stay in the app's while all others have moved. Throws
 * without the folder for all games, unless the app then plays from its own.
 */
internal suspend fun SaveRootAccess.ownFolders(
    definition: EmulatorDefinition,
    moved: Map<String, String>,
    root: String,
    read: suspend (String) -> String?,
): Map<String, String> {
    val source = definition.saveFolders?.perGame ?: return emptyMap()
    val global = moved[SaveFolders.SAVES]
    if (global != null && !source.keepsInApp) requireChosen(definition, global)
    val kept = global?.takeIf { source.keepsInApp }?.let { keptInApp(root, it) }.orEmpty()
    return kept + SaveFolders.ofGames(global, read(source.file)?.let(source::read).orEmpty())
}

/** The games that still play the app's own save though the [global] folder is set. None while that one isn't there. */
private suspend fun SaveRootAccess.keptInApp(
    root: String,
    global: String,
): Map<String, String> {
    val there = walk(global, SAVE_DEPTH) ?: return emptyMap()
    val own = walk("$root/saves", SAVE_DEPTH)
    val lives =
        entriesIn("$root/$LIVES")
            .filter { readText("$root/$LIVES/${it.path}")?.trim()?.trimEnd('/') == global.trimEnd('/') }
            .map { it.path }
            .toSet()
    return SaveFolders.keptInApp(root, own, there, lives)
}

/** Where Peanuts notes, per title ID, the global folder a game plays from (DefaultSaves.lives). */
private const val LIVES = "saves-folder"
private const val SAVE_DEPTH = 12

/**
 * The folders [second], at [path], holds [Place.depth] levels down that its folder, really at [primary],
 * doesn't have.
 */
internal suspend fun SaveRootAccess.secondaryFolders(
    second: Place,
    path: String,
    primary: String,
): List<Pair<String, String>> {
    val depth = checkNotNull(second.depth)
    val isBeside = { folder: String ->
        second.beside != null && folder.split('/').getOrNull(depth - 1) == second.beside
    }
    return entriesIn(path, if (second.beside == null) depth else depth + 1)
        .filter { it.isDirectory }
        .map { it.path }
        .filter { it.split('/').size == if (isBeside(it)) depth + 1 else depth }
        .filterNot { folder ->
            val parts = folder.split('/')
            exists("$primary/" + (if (isBeside(folder)) parts - parts[depth - 1] else parts).joinToString("/"))
        }.map { "${second.at}/$it" to "$path/$it" }
}
