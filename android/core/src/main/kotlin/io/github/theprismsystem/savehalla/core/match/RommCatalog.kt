package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.library.FileHashes
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.CatalogRom

/** The games RomM has on the platforms SaveHalla backs up. */
class RommCatalog(
    val roms: List<CatalogRom>,
    private val platformNames: Map<String, String> = emptyMap(),
    /** The IDs of the games RomM has a save or state of. */
    val saved: Set<Int> = emptySet(),
) {
    private val hashIndex: Map<String, List<CatalogRom>> =
        roms.flatMap { rom -> rom.hashes.map { it to rom } }.groupBy({ it.first }, { it.second })
    private val idIndex = roms.associateBy { it.id }
    private val titleIndex: Map<String, List<CatalogRom>> by lazy {
        roms.flatMap { rom -> rom.titleKeys.map { it to rom } }.groupBy({ it.first }, { it.second })
    }

    private val byPlatform = roms.groupBy { PlatformSlugs.canonical(it.platformSlug) }

    /** The games with an ID, by platform and ID. Updates and DLC have their game's, so they are left out. */
    private val titleIdIndex: Map<Pair<String, String>, List<CatalogRom>> by lazy {
        roms
            .filterNot(TitleIds::isAddOn)
            .mapNotNull { rom ->
                TitleIds.of(rom)?.let { (PlatformSlugs.canonical(rom.platformSlug) to it.lowercase()) to rom }
            }.groupBy({ it.first }, { it.second })
    }

    val size: Int get() = roms.size

    /**
     * ROMs on [platform] holding a file with this MD5 or SHA-1. On any platform when [platform] is
     * unknown. A CRC32 alone is too short to trust.
     */
    fun byHash(
        hashes: FileHashes,
        platform: String?,
    ): List<CatalogRom> =
        (hashIndex[hashes.md5].orEmpty() + hashIndex[hashes.sha1].orEmpty())
            .distinct()
            .filter { platform == null || PlatformSlugs.same(it.platformSlug, platform) }
            .withFiles()

    fun byTitleId(
        platform: String,
        titleId: String,
    ): List<CatalogRom> = titleIdIndex[PlatformSlugs.canonical(platform) to titleId.lowercase()].orEmpty().withFiles()

    fun byId(id: Int): CatalogRom? = idIndex[id]

    /** The ROMs on the RomM platform that is [platform] in sigil's names. */
    fun onPlatform(platform: String): List<CatalogRom> = byPlatform[PlatformSlugs.canonical(platform)].orEmpty()

    /** The ROMs on [platform] called [key], a [TitleKey]. */
    fun titled(
        platform: String,
        key: String,
    ): List<CatalogRom> = titleIndex[key].orEmpty().filter { PlatformSlugs.same(it.platformSlug, platform) }

    /** Whether a RomM game could be [game]'s file, going by its size alone. */
    fun mayHold(game: LocalGame): Boolean =
        roms.any { rom ->
            (game.platform == null || PlatformSlugs.same(rom.platformSlug, game.platform)) &&
                (rom.sizes.isEmpty() || rom.isArchive || rom.hasSizeOf(game))
        }

    /** Whether a RomM game on [game]'s system without a known ID has a file of just its size. */
    fun mayHoldUnnamed(game: LocalGame): Boolean =
        onPlatform(game.platform.orEmpty()).any { TitleIds.of(it) == null && it.hasSizeOf(game) }

    fun platformName(slug: String): String? = platformNames[slug]
}

/** Those with a file in RomM, or all when none has one. */
internal fun List<CatalogRom>.withFiles(): List<CatalogRom> = filter { it.hasFile }.ifEmpty { this }

/** RomM gives an archive's own size, though its hashes are those of the game inside. */
val CatalogRom.isArchive: Boolean get() = isArchive(fsName)

internal fun isArchive(name: String): Boolean = name.substringAfterLast('.').lowercase() in ARCHIVES

/** What a file of this game would be compared by, when only its name is known. */
val CatalogRom.titleKeys: List<String>
    get() = listOfNotNull(name, fsName).map(TitleKey::of).filter { it.isNotEmpty() }.distinct()

/** The regions RomM and the file name give this game. */
val CatalogRom.allRegions: Set<String> get() = Regions.ofRomm(regions) + Regions.inName(fsName)

fun CatalogRom.hasSizeOf(game: LocalGame): Boolean = game.size in sizes || game.contentSize in sizes

private val ARCHIVES = setOf("zip", "7z", "rar", "tar", "gz", "bz2", "xz")
