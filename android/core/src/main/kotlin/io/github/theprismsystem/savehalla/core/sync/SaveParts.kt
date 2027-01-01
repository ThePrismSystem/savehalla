package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.SavePart
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup

/** The games of [all] whose saves are in none of this app's parts. */
internal fun EmulatorDefinition.outsideParts(all: List<LocalGame>): List<LocalGame> =
    all.filter { game -> parts.none { it.has(game) } }

/** A group for each part of [definition] that the app has made the folder of, with its games among [all]. */
internal suspend fun SaveRootAccess.partsOf(
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
    all: List<LocalGame>,
): List<CoreGroup> =
    definition.parts.mapNotNull { part ->
        folderOf(definition, part, pkg, root)?.let { folder ->
            CoreGroup(
                definition.copy(
                    layout = part.layout,
                    platforms = listOf(part.platform),
                    packed = part.packed,
                    saveFolders = null,
                    fileSaves = null,
                    states = emptyList(),
                    parts = emptyList(),
                ),
                folder,
                saveFolder = null,
                all.filter(part::has).map { it.path }.toSet(),
                part.options,
                redirects = Redirects(part.folders.mapValues { PathTemplate.resolve(it.value, pkg, root = root) }),
            )
        }
    }

private suspend fun SaveRootAccess.folderOf(
    definition: EmulatorDefinition,
    part: SavePart,
    pkg: String,
    root: String,
): String? {
    val chosen =
        part.rootFrom?.let { from -> readSettings(from.file, pkg)?.let(from::value) }
    // The app falls back to its own folder, which has older saves or none.
    chosen?.trim()?.takeIf { missingCard(it) != null }?.let { throw cardOut(definition, it) }
    return listOfNotNull(chosen?.trim()?.trimEnd('/'), PathTemplate.resolve(part.root, pkg, root = root))
        .filter { it.startsWith("/") }
        .firstOrNull { exists(it) }
}

/** This access with the folders that the parts of [definition] have in another place than sigil looks. */
internal suspend fun SaveRootAccess.overParts(
    definition: EmulatorDefinition,
    pkg: String,
    root: String,
): SaveRootAccess =
    partsOf(definition, pkg, root, emptyList()).fold(this) { access, part -> part.redirects.over(access, part.root) }
