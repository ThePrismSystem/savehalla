package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.romm.CatalogRom

/** The systems whose every game has an ID of its own in its file, so none needs a hash to be told apart. */
object TitleIds {
    private val BRACKETED = Regex("""\[([0-9A-F]{16})]""", RegexOption.IGNORE_CASE)
    private val SONY = Regex("""(?<![A-Z0-9])([A-Z]{4})-?(\d{5})(?!\d)""")
    private val IN_NAMES: Map<String, (String) -> String?> =
        mapOf(
            // An update's or a DLC's ID ends otherwise, and isn't the game's.
            "switch" to { name -> bracketed(name)?.takeIf { it.endsWith("000") } },
            "3ds" to ::bracketed,
            // Sigil's ID for a Wii U game is the half that differs.
            "wiiu" to { name -> bracketed(name)?.takeLast(8) },
            "ps3" to ::sony,
            "psvita" to ::sony,
        )

    /** What sigil 2.0.0 gives, in RomM too, for a disc it takes the format or the maker of for a GameCube game. */
    private val NOT_IDS = setOf("4349534F", "53454741")

    /** Whether [titleId] is only the start of a disc sigil took for a GameCube game's ID. */
    fun isNone(titleId: String): Boolean = titleId.uppercase() in NOT_IDS

    /** Whether [rom]'s file is an update or DLC, going by the ID in its name. RomM gives these their game's ID. */
    fun isAddOn(rom: CatalogRom): Boolean =
        PlatformSlugs.same(rom.platformSlug, "switch") && bracketed(rom.fsName)?.endsWith("000") == false

    /** Whether every game on [platform] has an ID. */
    fun areOn(platform: String?): Boolean = platform != null && PlatformSlugs.canonical(platform) in IN_NAMES

    /** The ID in the file name of a game on [platform], or null. */
    fun inName(
        platform: String,
        name: String,
    ): String? = IN_NAMES[PlatformSlugs.canonical(platform)]?.invoke(name)

    /** The ID RomM has for [rom], or the one in its file name. Null when neither says. */
    fun of(rom: CatalogRom): String? =
        rom.titleId?.takeIf { it.isNotEmpty() && !isNone(it) } ?: inName(rom.platformSlug, rom.fsName)

    private fun bracketed(name: String) = BRACKETED.find(name)?.groupValues?.get(1)

    private fun sony(name: String) = SONY.find(name)?.let { it.groupValues[1] + it.groupValues[2] }
}
