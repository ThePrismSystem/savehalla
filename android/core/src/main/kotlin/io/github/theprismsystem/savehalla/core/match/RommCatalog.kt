package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.library.FileHashes
import io.github.theprismsystem.savehalla.core.romm.CatalogRom

/** The games RomM has on the platforms SaveHalla backs up. */
class RommCatalog(
    val roms: List<CatalogRom>,
    private val platformNames: Map<String, String> = emptyMap(),
) {
    private val hashIndex: Map<String, List<CatalogRom>> =
        roms.flatMap { rom -> rom.hashes.map { it to rom } }.groupBy({ it.first }, { it.second })
    private val idIndex = roms.associateBy { it.id }

    val size: Int get() = roms.size

    /**
     * ROMs on [platform] holding a file with this MD5 or SHA-1; on any platform when [platform] is
     * unknown. A CRC32 alone is too short to trust.
     */
    fun byHash(
        hashes: FileHashes,
        platform: String?,
    ): List<CatalogRom> =
        (hashIndex[hashes.md5].orEmpty() + hashIndex[hashes.sha1].orEmpty())
            .distinct()
            .filter { platform == null || PlatformSlugs.same(it.platformSlug, platform) }

    fun byTitleId(
        platform: String,
        titleId: String,
    ): List<CatalogRom> =
        roms.filter {
            it.titleId.equals(titleId, ignoreCase = true) &&
                PlatformSlugs.same(it.platformSlug, platform)
        }

    fun byId(id: Int): CatalogRom? = idIndex[id]

    /** The ROMs on the RomM platform that is [platform] in sigil's names. */
    fun onPlatform(platform: String): List<CatalogRom> = roms.filter { PlatformSlugs.same(it.platformSlug, platform) }

    fun platformName(slug: String): String? = platformNames[slug]
}
