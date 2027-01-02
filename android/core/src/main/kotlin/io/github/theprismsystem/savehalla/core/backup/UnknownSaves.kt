package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.asciiOfHex
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
import io.github.theprismsystem.savehalla.core.helper.FileEntry

/** What saves without a known game are called: those [withoutGame], and those [ofOtherSystems] than SaveHalla syncs. */
data class UnknownNames(
    val withoutGame: List<String> = emptyList(),
    val ofOtherSystems: List<String> = emptyList(),
) {
    companion object {
        /** Those that the last runs noted in [records], by package. */
        fun inAll(records: SyncRecords): Map<String, UnknownNames> =
            (records.savesWithoutGame.keys + records.savesOfOtherSystems.keys).associateWith {
                UnknownNames(records.savesWithoutGame[it].orEmpty(), records.savesOfOtherSystems[it].orEmpty())
            }
    }
}

/** What to call the saves of games that SaveHalla doesn't know. */
object UnknownSaves {
    /**
     * The names in [files] that are of no game: those of saves named after a game's file, when that is none of the
     * [known] names. A save with an ID for a name, and one that games share, tells nothing.
     */
    fun withoutGame(
        files: List<FileEntry>,
        known: Set<String>,
    ): List<String> {
        val names = known.map { it.lowercase() }.toSet()
        return files
            .filter { file -> !file.isDirectory && file.size > 0 && !file.path.hasSharedName() }
            .map { SaveClaims.stemsOfSave(it.path) }
            .filter { stems -> stems.isNotEmpty() && stems.none { it.lowercase() in names } }
            .map { stems -> stems.minBy { it.length } }
            .distinct()
            .sorted()
    }

    /**
     * What to call the save of [claim] when its game isn't known: the ID on a memory card or in the name of a
     * GCI file, or the folder of a PSP save. Null for other files, as those without a game can be the system's.
     */
    fun nameOf(claim: SaveClaim): String? =
        when {
            claim.owner != null && claim.path != XboxDriveImage.FILE ->
                claim.owner
                    .takeIf { it.isNotBlank() }
                    ?.readable()
            SaveLocator.PSP_SAVES in claim.path ->
                claim.path
                    .substringAfter(SaveLocator.PSP_SAVES)
                    .substringBefore('/', "")
                    .ifEmpty { null }
            else -> gciIdOf(claim.path)
        }

    /** A GameCube game's ID as on its disc. On a memory card, it is in hex. */
    private fun String.readable(): String =
        takeIf(HEX_ID::matches)?.let(::asciiOfHex)?.takeIf { id -> id.all { it in '0'..'9' || it in 'A'..'Z' } } ?: this

    private val HEX_ID = Regex("[0-9A-Fa-f]{8}")

    private fun String.hasSharedName(): Boolean =
        SaveLocator.isSharedVolume(this) || SaveLocator.PSP_SAVES in this || SaveClaims.needsId(substringAfterLast('/'))
}
