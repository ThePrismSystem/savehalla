package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.SaveRootSource
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import java.io.IOException

/** A file too large to be read as text. */
class FileTooLarge(
    path: String,
) : IOException("$path is too large to be a settings file")

/**
 * The emulator's settings file at [path], or null when there is none. While Android rewrites a shared
 * preferences file, the whole one is at `<file>.bak`, and the emulator itself goes by that one too.
 */
internal suspend fun SaveRootAccess.readSettings(path: String): String? {
    val backup = "$path.bak".takeIf { "/shared_prefs/" in path } ?: return readText(path)
    return readText(backup) ?: readText(path) ?: readText(backup)
}

/** As the other [readSettings], of the file that the [PathTemplate] [template] gives for [pkg] and its save [root]. */
internal suspend fun SaveRootAccess.readSettings(
    template: String,
    pkg: String,
    root: String? = null,
): String? = readSettings(PathTemplate.resolve(template, pkg, root = root))

/** A save root. [named] when the emulator's own settings name it. */
internal class FoundRoot(
    val path: String,
    val named: Boolean,
)

/** The folder the emulator's own settings name, else the first of the definition's that exists. */
internal suspend fun SaveRootAccess.saveRoot(
    definition: EmulatorDefinition,
    pkg: String,
): FoundRoot? {
    requireFinished(definition, pkg)
    val named =
        definition.saveRootFrom
            .filterNot { it.needsAllFiles && grants(pkg)?.allFiles == false }
            .firstNotNullOfOrNull { if (it.holds == null) rootFrom(it, definition.name, pkg) else rootHolding(it, pkg) }
    if (named != null && !exists(named)) {
        // A card taken out, or a folder gone: the default folder would hold other saves, or none.
        throw IOException("Can't find ${definition.name}'s saves. Its settings point to $named")
    }
    if (named != null) return FoundRoot(named, named = true)
    val found = definition.saveRoot.map { PathTemplate.resolve(it, pkg) }.filter { exists(it) }
    // Dolphin uses its old shared folder only while its own one is empty.
    val used =
        if (definition.skipEmptyRoots) {
            found.firstOrNull { !walk(it, 1)?.entries.isNullOrEmpty() }
        } else {
            definition.saveRootHolds?.let { folder -> found.firstOrNull { exists("$it/$folder") } }
        }
    return (used ?: found.firstOrNull())?.let { FoundRoot(it, named = false) }
}

/** The folder of the file that [source] names, while it is there. */
private suspend fun SaveRootAccess.rootHolding(
    source: SaveRootSource,
    pkg: String,
): String? =
    readSettings(source.file, pkg)
        ?.let(source::read)
        ?.takeIf { exists(it) }
        ?.let(source::folderOfFile)

/** The save root [source] names for the emulator [name], or null. */
private suspend fun SaveRootAccess.rootFrom(
    source: SaveRootSource,
    name: String,
    pkg: String,
): String? {
    val text = readSettings(source.file, pkg)
    val folder = source.folder?.takeIf { text != null && source.read(text) != null }
    if (folder == null) return if (source.folder == null) text?.let(source::rootFrom) else null
    val card = if (PathTemplate.SD_CARD in folder) cards().firstOrNull() ?: throw noCard(name) else ""
    return PathTemplate.resolve(folder.replace(PathTemplate.SD_CARD, card), pkg)
}

private fun noCard(name: String) =
    IOException("$name's settings put its saves on an SD card, and there's none in. Put it back, then sync again.")

/**
 * Whether [found] is where [definition]'s emulator keeps saves only because its setting for that is gone since
 * the last run. The setting may just not have been readable whole, so the first run to see it stops.
 */
internal fun SyncStores.isDoubtful(
    definition: EmulatorDefinition,
    pkg: String,
    found: FoundRoot,
): Boolean {
    val known = records.read()
    val last = known.saveRoots[pkg]
    val moved = last != null && last != found.path && definition.saveRootFrom.isNotEmpty() && !found.named
    return moved && known.movedRoots[pkg] != found.path
}

/** Throws while the app of [definition] still has saves to put in place. Nothing is read or written until then. */
private suspend fun SaveRootAccess.requireFinished(
    definition: EmulatorDefinition,
    pkg: String,
) {
    val name = definition.name
    if (definition.unfinished?.let { exists(PathTemplate.resolve(it, pkg)) } == true) {
        throw IOException("$name has saves that it must still put in place. Open $name, close it, then sync again.")
    }
}

/** The save root of a run, which throws when there was one and it's gone, or when it [isDoubtful]. */
internal suspend fun SyncStores.rootOfRun(
    definition: EmulatorDefinition,
    pkg: String,
    access: SaveRootAccess,
): String? {
    val found = access.saveRoot(definition, pkg)
    val last = records.read().saveRoots[pkg]
    if (found == null) {
        // An SD card taken out, or a folder gone: say so instead of syncing as if it had no saves.
        if (last != null) throw IOException("Can't find ${definition.name}'s saves. Last time they were in $last")
        return null
    }
    if (isDoubtful(definition, pkg, found)) {
        records.update { it.copy(movedRoots = it.movedRoots + (pkg to found.path)) }
        throw IOException(
            "${definition.name}'s settings no longer name $last, where its saves were. " +
                "SaveHalla looks once more, then uses ${found.path}",
        )
    }
    if (found.path == last && pkg in records.read().movedRoots) {
        records.update { it.copy(movedRoots = it.movedRoots - pkg) }
    }
    return found.path
}

/** [access], noting in [cut] the folders whose listing stopped short, which can hide a setting or a game. */
internal class WalkWatch(
    private val access: SaveRootAccess,
) : SaveRootAccess by access {
    val cut = linkedSetOf<String>()

    override suspend fun walk(
        root: String,
        maxDepth: Int,
    ): Walked? = access.walk(root, maxDepth).also { if (it?.truncated == true) cut += root }
}

/** The text of [definition]'s key file, or null when there is none. One that can't be read doesn't stop a sync. */
internal suspend fun SaveRootAccess.keysOf(
    definition: EmulatorDefinition,
    pkg: String,
): String? =
    try {
        definition.keyFile?.let { readText(PathTemplate.resolve(it, pkg)) }
    } catch (e: HelperUnavailable) {
        throw e
    } catch (_: IOException) {
        null
    }
