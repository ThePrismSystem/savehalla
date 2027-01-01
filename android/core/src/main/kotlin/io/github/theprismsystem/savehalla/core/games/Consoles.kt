package io.github.theprismsystem.savehalla.core.games

import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.TitleIds
import io.github.theprismsystem.savehalla.core.romm.CatalogRom

/** The names of the consoles that the lists of games are in groups by. */
object Consoles {
    private const val SWITCH = "switch"
    private const val SWITCH_2 = "Nintendo Switch 2"
    private const val MICROSOFT = "Microsoft"
    private const val NINTENDO = "Nintendo"
    private const val SEGA = "Sega"
    private const val SONY = "Sony"

    /** How the IDs of Switch 2 games start. Sigil, and RomM for some files, count them as Switch games. */
    private const val SWITCH_2_ID = "0400"

    private class Console(
        val slug: String,
        val name: String,
        val company: String,
    )

    /** By company, then in the order they came out. Each slug is sigil's or RomM's, aliases left out. */
    private val ALL =
        listOf(
            Console("xbox", "Xbox", MICROSOFT),
            Console("xbox360", "Xbox 360", MICROSOFT),
            Console("gb", "Game Boy", NINTENDO),
            Console("n64", "Nintendo 64", NINTENDO),
            Console("gbc", "Game Boy Color", NINTENDO),
            Console("gba", "Game Boy Advance", NINTENDO),
            Console("gamecube", "GameCube", NINTENDO),
            Console("nds", "Nintendo DS", NINTENDO),
            Console("wii", "Wii", NINTENDO),
            Console("3ds", "Nintendo 3DS", NINTENDO),
            Console("wiiu", "Wii U", NINTENDO),
            Console(SWITCH, "Nintendo Switch", NINTENDO),
            Console("", SWITCH_2, NINTENDO),
            Console("sms", "Master System", SEGA),
            Console("genesis", "Mega Drive / Genesis", SEGA),
            Console("gamegear", "Game Gear", SEGA),
            Console("segacd", "Sega CD", SEGA),
            Console("sega32", "Sega 32X", SEGA),
            Console("saturn", "Sega Saturn", SEGA),
            Console("dreamcast", "Dreamcast", SEGA),
            Console("psx", "PlayStation", SONY),
            Console("ps2", "PlayStation 2", SONY),
            Console("psp", "PSP", SONY),
            Console("ps3", "PlayStation 3", SONY),
            Console("psvita", "PS Vita", SONY),
            Console("pico", "PICO-8", ""),
            Console("scummvm", "ScummVM", ""),
        )

    private val NAMES = ALL.filter { it.slug.isNotEmpty() }.associate { PlatformSlugs.canonical(it.slug) to it.name }

    private val PLACES = ALL.withIndex().associate { (place, console) -> console.name to place }

    /** Names of consoles by company, then age. Others follow by name, and games without a console come last. */
    val ORDER: Comparator<String> =
        compareBy<String> { it.isEmpty() }.thenBy { PLACES[it] ?: ALL.size }.thenBy { it.lowercase() }

    /** The company that made the console called [name], or empty for one that isn't known here. */
    fun companyOf(name: String): String = PLACES[name]?.let { ALL[it].company }.orEmpty()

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
