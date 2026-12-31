package io.github.theprismsystem.savehalla.core.games

import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.TitleIds
import io.github.theprismsystem.savehalla.core.romm.CatalogRom

/** The names of the consoles that the lists of games are in groups by. */
object Consoles {
    private const val SWITCH = "switch"
    private const val SWITCH_2 = "Nintendo Switch 2"

    /** How the IDs of Switch 2 games start. Sigil, and RomM for some files, count them as Switch games. */
    private const val SWITCH_2_ID = "0400"

    /** By every sigil and RomM slug that a definition's platforms can have, aliases left out. */
    private val NAMES =
        mapOf(
            "3ds" to "Nintendo 3DS",
            "dreamcast" to "Dreamcast",
            "gamecube" to "GameCube",
            "gamegear" to "Game Gear",
            "gb" to "Game Boy",
            "gba" to "Game Boy Advance",
            "gbc" to "Game Boy Color",
            "genesis" to "Mega Drive / Genesis",
            "n64" to "Nintendo 64",
            "nds" to "Nintendo DS",
            "ps2" to "PlayStation 2",
            "ps3" to "PlayStation 3",
            "psp" to "PSP",
            "psvita" to "PS Vita",
            "psx" to "PlayStation",
            "saturn" to "Sega Saturn",
            "segacd" to "Sega CD",
            "sega32" to "Sega 32X",
            "sms" to "Master System",
            SWITCH to "Nintendo Switch",
            "wii" to "Wii",
            "wiiu" to "Wii U",
            "xbox" to "Xbox",
            "xbox360" to "Xbox 360",
        ).mapKeys { PlatformSlugs.canonical(it.key) }

    /** The console of [game], going by its RomM game [rom] first. Empty when neither tells. */
    fun nameOf(
        game: LocalGame?,
        rom: CatalogRom?,
    ): String {
        val slug = rom?.platformSlug ?: game?.platform ?: return ""
        val id = game?.titleId.orEmpty().ifEmpty { rom?.let(TitleIds::of).orEmpty() }
        val isSwitch2 = slug.equals("switch-2", ignoreCase = true) || id.startsWith(SWITCH_2_ID)
        return if (isSwitch2 && PlatformSlugs.same(slug, SWITCH)) {
            SWITCH_2
        } else {
            NAMES[PlatformSlugs.canonical(slug)] ?: slug
        }
    }
}

/** These rows by the console that [name] gives each, in the order of the names. Those without one come last. */
fun <T> List<T>.byConsole(name: (T) -> String): List<Pair<String, List<T>>> =
    groupBy(name).toList().sortedWith(compareBy({ it.first.isEmpty() }, { it.first.lowercase() }))
