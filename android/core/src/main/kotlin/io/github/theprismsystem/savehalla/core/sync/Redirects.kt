package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.DolphinCards
import io.github.theprismsystem.savehalla.core.definitions.DolphinNands
import io.github.theprismsystem.savehalla.core.definitions.EdenSaves
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GameSettingsFiles
import io.github.theprismsystem.savehalla.core.definitions.IniFile
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.SaveFolders
import io.github.theprismsystem.savehalla.core.definitions.SecondaryRoot
import java.io.IOException

/**
 * Folders below a save root that the emulator keeps somewhere else. Each maps the relative path a
 * layout expects, such as `saves/<title id>`, to the real folder the player chose. Sigil and the
 * backup see one root, and each path is read from where the save really is.
 */
data class Redirects(
    val folders: Map<String, String>,
) {
    /** Where [relative] below [root] really is: the longest redirected folder that holds it wins. */
    fun real(
        root: String,
        relative: String,
    ): String {
        val key = keyOf(relative) ?: return if (relative.isEmpty()) root else "$root/$relative"
        val rest = relative.removePrefix(key).removePrefix("/")
        val folder = folders.getValue(key)
        return if (rest.isEmpty()) folder else "$folder/$rest"
    }

    /** The real folder that holds [relative], or null when it isn't redirected. */
    fun folderOf(relative: String): String? = keyOf(relative)?.let(folders::getValue)

    /** The redirected folders below [relative], relative to it. */
    fun below(relative: String): List<String> =
        folders.keys
            .filter { relative.isEmpty() || it.startsWith("$relative/") }
            .map { if (relative.isEmpty()) it else it.removePrefix("$relative/") }

    private fun keyOf(relative: String): String? =
        folders.keys.filter { relative == it || relative.startsWith("$it/") }.maxByOrNull { it.length }

    /** [access] reading [root] through these redirects, or [access] itself when there are none. */
    fun over(
        access: SaveRootAccess,
        root: String,
    ): SaveRootAccess = if (folders.isEmpty()) access else RedirectedRootAccess(access, root, this)
}

/**
 * The folders [definition]'s settings move out of its save root. None for most emulators. One on an
 * SD card that isn't in fails the run, as a missing save root does, so its saves aren't taken for
 * none.
 */
suspend fun SaveRootAccess.redirectsFor(
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
): Redirects {
    val file = { template: String -> PathTemplate.resolve(template, pkg, root = root) }
    val folders = definition.saveFolders
    val global = folders?.global?.let { source -> readSettings(file(source.file))?.let(source::rootFrom) }
    val perGame = folders?.perGame?.let { source -> readSettings(file(source.file))?.let(source::read) }
    val moved =
        folders
            ?.moved(
                root,
                // On a card that's out, the folder may well be there: the check below stops the run.
                isThere = { path -> offMissingCard(listOf(path)) != null || exists(path) },
            ) { readSettings(file(it)) }
            .orEmpty()
    val seconds =
        folders?.secondaryRoots.orEmpty().mapNotNull { second ->
            second.from
                .firstNotNullOfOrNull { source -> readSettings(file(source.file))?.let(source::rootFrom) }
                ?.trimEnd('/')
                ?.let { second to it }
        }
    val secondary =
        seconds.flatMap { (second, path) ->
            secondaryFolders(second, path, moved[second.folder] ?: "$root/${second.folder}")
        }
    val cards =
        definition.dolphinCards
            ?.let { readSettings(file(it)) }
            ?.let(DolphinCards::redirects)
            .orEmpty()
    val kept = global?.let { keptInApp(root, it) }.orEmpty()
    val others =
        cards + moved + secondary + newerSaves(folders, moved, root) + kept +
            SaveFolders.redirects(global, perGame.orEmpty()).folders + gameNands(definition, pkg, root) +
            gameCards(definition, pkg, root)
    val own = definition.gameSettings
    val games =
        own
            ?.let {
                gameMovedFiles(it, moved[it.folder] ?: "$root/${it.folder}") { folder ->
                    moved[folder]
                        ?: "$root/$folder"
                }
            }.orEmpty()
    val gameFiles = games.filter { (key, _) -> key !in others && own?.moves.orEmpty().none { it.file == key } }
    offMissingCard(others.values + games.map { it.second } + seconds.map { it.second })?.let { path ->
        throw cardOut(definition, path)
    }
    return Redirects(others + gameFiles)
}

/** The games that still play the app's own save though the [global] folder is set. None while that one isn't there. */
private suspend fun SaveRootAccess.keptInApp(
    root: String,
    global: String,
): Map<String, String> {
    val there = walk(global, SAVE_DEPTH) ?: return emptyMap()
    val own = walk("$root/saves", SAVE_DEPTH)
    val lives =
        walk("$root/$LIVES", 1)
            ?.entries
            .orEmpty()
            .filter { readText("$root/$LIVES/${it.path}")?.trim()?.trimEnd('/') == global.trimEnd('/') }
            .map { it.path }
            .toSet()
    return SaveFolders.keptInApp(root, own, there, lives)
}

/** Where Peanuts notes, per title ID, the global folder a game plays from (DefaultSaves.lives). */
private const val LIVES = "saves-folder"
private const val SAVE_DEPTH = 12

/** Eden's newer save folders, wherever its settings [moved] the saves. */
private suspend fun SaveRootAccess.newerSaves(
    folders: SaveFolders?,
    moved: Map<String, String>,
    root: String,
): Map<String, String> {
    if (folders?.edenNewer != true) return emptyMap()
    val nand = moved["nand"] ?: "$root/nand"
    val saves = moved[EdenSaves.SAVES] ?: "$nand/user/save"
    return EdenSaves.redirects(
        saves,
        walk("$saves/${EdenSaves.ACCOUNTS}", EdenSaves.DEPTH),
        walk("$saves/${EdenSaves.DEVICES}", EdenSaves.DEPTH),
    )
}

/** The Wii folders games' own Dolphin settings name. */
private suspend fun SaveRootAccess.gameNands(
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
): Map<String, String> {
    if (definition.dolphinCards == null) return emptyMap()
    val nands = DolphinNands.named(gameSettings(definition, pkg, root))
    offMissingCard(nands.values.toList())?.let { throw cardOut(definition, it) }
    return nands
        .map { (id, nand) -> DolphinNands.redirects(id, nand, walk(DolphinNands.titlesIn(nand), 2)) }
        .fold(emptyMap()) { all, more -> all + more }
}

/** The memory cards of games' own that their Dolphin settings name, so the scan sees them. */
private suspend fun SaveRootAccess.gameCards(
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
): Map<String, String> {
    if (definition.dolphinCards == null) return emptyMap()
    val cards =
        gameSettings(definition, pkg, root).flatMap { (file, text) ->
            DolphinCards.ofGame(listOf(IniFile.parse(text))).map { (card, path) ->
                DolphinCards.listedAs(card, file) to path
            }
        }
    offMissingCard(cards.map { it.second })?.let { throw cardOut(definition, it) }
    return cards.filter { (_, path) -> exists(path) }.toMap()
}

private fun cardOut(
    definition: EmulatorDefinition,
    path: String,
) = IOException("Can't find ${definition.name}'s saves in $path. Put back the SD card they're on, then sync again.")

/** The first of [paths] on a removable volume, such as `/storage/1234-ABCD`, that isn't there. */
private suspend fun SaveRootAccess.offMissingCard(paths: List<String>): String? =
    paths.firstOrNull { path -> volumeOf(path)?.let { !exists(it) } == true }

private fun volumeOf(path: String): String? {
    val name = path.removePrefix("/storage/").takeIf { it != path }?.substringBefore('/') ?: return null
    return if (name.isEmpty() || name in INTERNAL_VOLUMES) null else "/storage/$name"
}

/** Internal storage, always there: `/storage/emulated` and its alias `/storage/self`. */
private val INTERNAL_VOLUMES = setOf("emulated", "self")

/**
 * Files games' own settings name by an absolute path, each listed by its name below its move's
 * folder, so the scan sees them. A relative one is in that folder already. One named like a file
 * that folder has stays unlisted, as it would hide that file from every game. [folder] is where the
 * settings files really are, and [base] gives a move's folder as a real path.
 */
private suspend fun SaveRootAccess.gameMovedFiles(
    own: GameSettingsFiles,
    folder: String,
    base: (String) -> String,
): List<Pair<String, String>> {
    if (own.moves.isEmpty()) return emptyList()
    return walk(folder, 1)
        ?.entries
        .orEmpty()
        .filter { !it.isDirectory && it.path.endsWith(".ini") }
        .mapNotNull { readText("$folder/${it.path}")?.let(IniFile::parse) }
        .flatMap { ini ->
            own.moves.mapNotNull { move ->
                ini[move.section]?.get(move.key)?.takeIf { it.startsWith("/") }?.let {
                    "${move.relativeTo}/${it.substringAfterLast('/')}" to it
                }
            }
        }.filterNot { (key, _) -> exists("${base(key.substringBeforeLast('/'))}/${key.substringAfterLast('/')}") }
}

/**
 * The folders [second], at [path], holds [SecondaryRoot.depth] levels down that its folder, really at [primary],
 * doesn't have.
 */
private suspend fun SaveRootAccess.secondaryFolders(
    second: SecondaryRoot,
    path: String,
    primary: String,
): List<Pair<String, String>> =
    walk(path, second.depth)
        ?.entries
        .orEmpty()
        .filter { it.isDirectory && it.path.count { c -> c == '/' } == second.depth - 1 }
        .filterNot { exists("$primary/${it.path}") }
        .map { "${second.folder}/${it.path}" to "$path/${it.path}" }
