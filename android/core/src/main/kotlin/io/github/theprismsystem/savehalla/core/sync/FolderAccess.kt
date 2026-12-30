package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.helper.FolderGrants

/**
 * Whether an app with these grants can reach the folder [link] names. An app keeps the link in its settings
 * when Android forgets the player's permission, as after a move to another device.
 */
internal fun FolderGrants.reaches(link: String): Boolean {
    val picked = DocumentTree.pickedFolder(link) ?: return true
    return trees.any { DocumentTree.pickedFolder(it) == picked }
}

/**
 * What to tell the player when the emulator's settings name a folder it may not open any more. Null when it
 * may, or when nothing says.
 */
internal suspend fun SaveRootAccess.lostFolderNote(
    definition: EmulatorDefinition,
    pkg: String,
): String? {
    val link =
        definition.saveRootFrom.firstNotNullOfOrNull { source ->
            readSettings(PathTemplate.resolve(source.file, pkg))?.let(source::read)
        }
    val picked = link?.takeIf { DocumentTree.pickedFolder(it) != null }
    val lost = picked != null && grants(pkg)?.let { !it.allFiles && !it.reaches(picked) } == true
    return if (lost) {
        "${definition.name} can't open ${DocumentTree.toPath(link)} any more. Choose that folder again in its settings."
    } else {
        null
    }
}
