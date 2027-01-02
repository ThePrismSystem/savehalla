package io.github.theprismsystem.savehalla.core.backup

/** A save some game must own: the file at [path], or on a memory card there, the saves of [owner]. */
data class SaveClaim(
    val path: String,
    val owner: String? = null,
)

/** What saves say of the games they're from, before those games are known. */
internal object SaveClaims {
    /** Files under the save folders of every Wii that belong to its system. */
    private val WII_SYSTEM = Regex("""^Wii/(?!title/0001000[0145]/).*""", RegexOption.IGNORE_CASE)

    /**
     * What an Xbox 360 profile keeps for itself, under the dashboard's title ID. It has a file of achievements
     * for each game, named after the game's ID.
     */
    private val XBOX_PROFILE = Regex("""^content/[^/]+/FFFE07D1/.*""", RegexOption.IGNORE_CASE)

    /** The files among [files] that some game's saves can be, each card once per game on it. */
    fun unclaimed(
        files: List<String>,
        cardIds: (String) -> List<String>,
    ): Set<SaveClaim> =
        files
            .filterNot { WII_SYSTEM.matches(it) || XBOX_PROFILE.matches(it) }
            .flatMap { path ->
                if (SaveLocator.isCard(path)) cardIds(path).map { SaveClaim(path, it) } else listOf(SaveClaim(path))
            }.toSet()

    /** Whether [claim] is a save of [target]'s. */
    fun isOf(
        claim: SaveClaim,
        target: GameTarget,
    ): Boolean =
        FlycastCards.isOf(target, claim.path) ||
            !target.isOfOtherMaker(claim.path) &&
            idsOf(target).any {
                claim.owner?.equals(it, ignoreCase = true)
                    ?: SwitchFolders.ownerPart(claim.path).contains(it, ignoreCase = true)
            }

    /** What games are called whose saves RetroArch's cores or melonDS keep at [path], going by its file name. */
    fun stemsIn(path: String): List<String> {
        val name = path.substringAfterLast('/')
        return stemsOf(name, name.indices.filter { name[it] == '.' })
    }

    /** As [stemsIn], but nothing unless the file is named as a save. The games themselves can be in the folder too. */
    fun stemsOfSave(path: String): List<String> {
        val name = path.substringAfterLast('/')
        return stemsOf(
            name,
            name.indices.filter { name[it] == '.' && SaveLocator.STEM_SAVE.matches(name.substring(it + 1)) },
        )
    }

    private fun stemsOf(
        name: String,
        ends: List<Int>,
    ): List<String> {
        val stems = ends.map { name.substring(0, it) }
        return stems + stems.map { it.replace(KRONOS_CARTRIDGE, "") }
    }

    private val KRONOS_CARTRIDGE = Regex("""-ext\d+[KM]$""")

    /** Whether the file at [path] is called what RetroArch's cores call saves and states. */
    fun hasSaveName(path: String): Boolean {
        val name = path.substringAfterLast('/')
        return SaveLocator.STEM_SAVE.matches(name.substringAfterLast('.')) || STATE.containsMatchIn(name)
    }

    private val STATE = Regex("""\.state\d*$""")

    /** Whether the save at [path] in a core's folder is named after an ID or shared, so a game's name can't find it. */
    fun needsId(path: String): Boolean =
        path.startsWith(SaveLocator.PSP_SAVES) ||
            SaveLocator.ID_CARD.matches(path) ||
            SaveLocator.SHARED_CARD.matches(path) ||
            SaveLocator.SHARED_VOLUMES.values.any { it.matches(path) }
}
