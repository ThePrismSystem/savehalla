package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.romm.CatalogRom

/** The systems whose every game has an ID of its own in its file, so none needs a hash to be told apart. */
object TitleIds {
    private val BRACKETED = Regex("""\[([0-9A-F]{16})]""", RegexOption.IGNORE_CASE)
    private val ADD_ON = Regex("""\[([0-9A-F]{13}[0-9A-FX]{3})]""", RegexOption.IGNORE_CASE)
    private val SONY = Regex("""(?<![A-Z0-9])([A-Z]{4})-?(\d{5})(?!\d)""")
    private const val ID_LENGTH = 16
    private const val HEX = 16
    private const val GAME_STEP = 0x2000uL
    private const val UPDATE = 0x800uL
    private const val DLC = 0x1000uL
    private val IN_NAMES: Map<String, (String) -> String?> =
        mapOf(
            // An update's or a DLC's ID isn't the game's.
            "switch" to { name -> BRACKETED.findAll(name).map { it.groupValues[1] }.firstOrNull { !isOfAddOn(it) } },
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

    /**
     * Whether the Switch ID [id] is an update's or a DLC's. A game's ID is a multiple of 0x2000. Its update
     * has 0x800 more and its DLC 0x1000 or more. A game's other programs come right after it.
     */
    fun isOfAddOn(id: String): Boolean {
        val offset = (id.toULongOrNull(HEX) ?: 0uL) % GAME_STEP
        return id.length == ID_LENGTH && (offset == UPDATE || offset >= DLC)
    }

    /** The ID of the game that the Switch ID [id] is of: the game itself, or what the update or DLC is for. */
    fun gameOf(id: String): String = "%016X".format((id.toULong(HEX) / GAME_STEP * GAME_STEP).toLong())

    /** Whether [rom]'s file is an update or DLC, going by the ID in its name. RomM gives these their game's ID. */
    fun isAddOn(rom: CatalogRom): Boolean = gameOfAddOn(rom) != null

    /** The ID of the game that [rom]'s file is an update or DLC for, going by its name. Null when it's neither. */
    fun gameOfAddOn(rom: CatalogRom): String? {
        // A file with the game and its update can name both.
        if (!PlatformSlugs.same(rom.platformSlug, "switch") || inName("switch", rom.fsName) != null) return null
        // Several DLC in one file have an x for the digits that differ.
        return ADD_ON
            .findAll(rom.fsName)
            .map { it.groupValues[1].replace('x', '0', ignoreCase = true) }
            .firstOrNull(::isOfAddOn)
            ?.let(::gameOf)
    }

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
