package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.match.PlatformSlugs

/**
 * The sigil layouts of each console whose saves sigil can put in one another's place.
 * `SaveFamiliesDeviceTest` copies a save through each pair, so a layout goes in only with a case there.
 *
 * hakuX and X1 BOX aren't here, though their files are the same. Many Xbox games sign their saves with keys of the
 * console, which the two don't share, so a game can call the save of the other one damaged.
 */
object SaveFamilies {
    /** The layouts that an earlier version took for one family. */
    private val PARTED = setOf("hakux", "x1box")

    /** Whether an earlier version copied saves between the two layouts, and this one doesn't. */
    internal fun areParted(
        layout: String,
        other: String,
    ): Boolean = layout != other && layout in PARTED && other in PARTED

    private val GAME_BOY = setOf("gambatte", "mgba", "mgba_standalone", "sameboy", "vbam")

    private val FAMILIES =
        mapOf(
            "psx" to
                setOf("duckstation", "armsx1", "swanstation", "mednafen_psx_hw", "mednafen_psx", "pcsx_rearmed"),
            "psp" to setOf("ppsspp_standalone", "ppsspp"),
            "nds" to setOf("melonds", "libretro", "melondsds", "desmume"),
            "gb" to GAME_BOY,
            "gbc" to GAME_BOY,
            "gba" to setOf("mgba", "mgba_standalone", "gpsp", "vba_next", "vbam"),
            "n64" to setOf("mupen64plus_next", "mupen64plus_standalone"),
            "ps3" to setOf("aps3e", "armsx3", "rpcs3"),
            "switch" to setOf("eden", "citron", "lemon", "peanuts"),
        )

    /** The layouts whose saves of a [platform] game an emulator with [layout] can take, its own included. */
    fun layoutsWith(
        layout: String,
        platform: String,
    ): Set<String> =
        FAMILIES.entries
            .firstOrNull { (console, layouts) -> PlatformSlugs.same(console, platform) && layout in layouts }
            ?.value
            ?: setOf(layout)
}
