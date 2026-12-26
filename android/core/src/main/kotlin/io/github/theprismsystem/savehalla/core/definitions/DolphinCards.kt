package io.github.theprismsystem.savehalla.core.definitions

/**
 * Where Dolphin.ini's [Core] settings move memory card A, as redirects from the paths the
 * dolphin_standalone layout reads. Dolphin adds the game's region to a custom card file's name and
 * a custom GCI folder's path, and replaces any region already there. A GCI folder override is used
 * as it is.
 */
object DolphinCards {
    /** Dolphin's region folder and file names. A custom GCI folder names Japan's JPN. */
    private val REGIONS = mapOf("USA" to "USA", "EUR" to "EUR", "JAP" to "JPN")

    /** What a card smaller than 2043 blocks has in its name after the region. */
    private val SIZES = listOf("", ".59", ".123", ".251", ".507", ".1019")
    private val CARD_REGIONS = listOf("USA", "JAP", "EUR", "DEV")
    private val FOLDER_REGIONS = listOf("USA", "JPN", "EUR", "DEV")

    fun redirects(ini: String): Map<String, String> {
        val core = IniFile.parse(ini)["Core"].orEmpty()
        return card(core["MemcardAPath"]) + gciFolder(core["GCIFolderAPathOverride"], core["GCIFolderAPath"])
    }

    private fun card(setting: String?): Map<String, String> {
        val path = setting?.replace('\\', '/')?.takeIf { it.isNotBlank() } ?: return emptyMap()
        val dir = path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val file = path.substringAfterLast('/')
        val ext = file.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        val name = file.removeSuffix(ext).withoutRegion(".", CARD_REGIONS)
        return REGIONS.keys
            .flatMap { region ->
                SIZES.map { size -> "GC/MemoryCardA.$region$size.raw" to "$dir$name.$region$size$ext" }
            }.toMap()
    }

    private fun gciFolder(
        override: String?,
        setting: String?,
    ): Map<String, String> {
        val used = override?.replace('\\', '/')?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        val base =
            setting
                ?.replace(
                    '\\',
                    '/',
                )?.trimEnd('/')
                ?.takeIf { it.isNotEmpty() }
                ?.withoutRegion("/", FOLDER_REGIONS)
        return when {
            used != null -> REGIONS.keys.associate { "GC/$it/Card A" to used }
            base != null -> REGIONS.entries.associate { (layout, folder) -> "GC/$layout/Card A" to "$base/$folder" }
            else -> emptyMap()
        }
    }

    private fun String.withoutRegion(
        separator: String,
        regions: List<String>,
    ): String = regions.firstOrNull { endsWith("$separator$it") }?.let { removeSuffix("$separator$it") } ?: this
}
