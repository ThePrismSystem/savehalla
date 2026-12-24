package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.DolphinCards
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GameSettingsFiles
import io.github.theprismsystem.savehalla.core.definitions.IniFile
import io.github.theprismsystem.savehalla.core.definitions.SaveFolders
import io.github.theprismsystem.savehalla.core.definitions.SecondaryRoot

/**
 * Folders below a save root that the emulator keeps somewhere else: the relative path a layout
 * expects, such as `saves/<title id>`, to the real folder the player picked. Sigil and the backup
 * see one root, and each path is read from where the save really is.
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

/** The folders [definition]'s settings move out of its save root; none for most emulators. */
suspend fun SaveRootAccess.redirectsFor(
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
): Redirects {
    val file = { template: String -> EmulatorFolders.file(template, pkg, root) }
    val folders = definition.saveFolders
    val global = folders?.global?.let { source -> readText(file(source.file))?.let(source::rootFrom) }
    val perGame = folders?.perGame?.let { source -> readText(file(source.file))?.let(source::read) }
    val moved = folders?.moved(root) { readText(file(it)) }.orEmpty()
    val secondary =
        folders?.secondaryRoots.orEmpty().flatMap { second ->
            secondaryFolders(second, moved[second.folder] ?: "$root/${second.folder}", file)
        }
    val cards =
        definition.dolphinCards
            ?.let { readText(file(it)) }
            ?.let(DolphinCards::redirects)
            .orEmpty()
    val others = cards + moved + secondary + SaveFolders.redirects(global, perGame.orEmpty()).folders
    val gameFiles =
        definition.gameSettings
            ?.let { own ->
                gameMovedFiles(own, moved[own.folder] ?: "$root/${own.folder}") { moved[it] ?: "$root/$it" }
                    .filter { (key, _) -> key !in others && own.moves.none { it.file == key } }
            }.orEmpty()
    return Redirects(others + gameFiles)
}

/**
 * Files games' own settings name by an absolute path, each listed by its name below its move's folder, so the
 * scan sees them; a relative one is in that folder already. One named like a file that folder has stays
 * unlisted, as it would hide that file from every game. [folder] is where the settings files really are, and
 * [base] gives a move's folder as a real path.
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

/** The folders [second] holds [SecondaryRoot.depth] levels down that its folder, really at [primary], doesn't have. */
private suspend fun SaveRootAccess.secondaryFolders(
    second: SecondaryRoot,
    primary: String,
    file: (String) -> String,
): List<Pair<String, String>> {
    val path =
        second.from
            .firstNotNullOfOrNull { source -> readText(file(source.file))?.let(source::rootFrom) }
            ?.trimEnd('/')
            ?: return emptyList()
    return walk(path, second.depth)
        ?.entries
        .orEmpty()
        .filter { it.isDirectory && it.path.count { c -> c == '/' } == second.depth - 1 }
        .filterNot { exists("$primary/${it.path}") }
        .map { "${second.folder}/${it.path}" to "$path/${it.path}" }
}
