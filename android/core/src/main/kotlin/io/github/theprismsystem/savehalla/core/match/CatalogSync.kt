package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RomPage
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommPlatform
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.serialization.Serializable

/** The catalog calls of [RommClient]. */
interface CatalogSource {
    suspend fun platforms(): List<RommPlatform>

    suspend fun roms(
        platformId: Int,
        offset: Int,
        limit: Int,
    ): RomPage
}

@Serializable
data class CatalogCache(
    val roms: List<CatalogRom> = emptyList(),
    /** RomM's name for each platform slug read. */
    val platforms: Map<String, String> = emptyMap(),
)

/** Reads RomM's games for the given platforms and keeps the last copy for when RomM can't be reached. */
class CatalogSync(
    private val client: CatalogSource,
    private val store: JsonFileStore<CatalogCache>,
) {
    /** [platforms] are sigil platform slugs, such as gamecube or psx. */
    suspend fun refresh(platforms: Set<String>): RommCatalog {
        val wanted = client.platforms().filter { platform -> platforms.any { PlatformSlugs.same(it, platform.slug) } }
        val roms = wanted.flatMap { allRoms(it.id) }
        val names = wanted.associate { it.slug to it.name }
        store.write(CatalogCache(roms, names))
        return RommCatalog(roms, names)
    }

    fun cached(): RommCatalog = store.read().let { RommCatalog(it.roms, it.platforms) }

    private suspend fun allRoms(platformId: Int): List<CatalogRom> {
        val roms = mutableListOf<CatalogRom>()
        do {
            val page = client.roms(platformId, roms.size, PAGE)
            roms += page.items
            // Without a total, a page shorter than asked for is the last.
            val more = page.items.isNotEmpty() && (page.total?.let { roms.size < it } ?: (page.items.size == PAGE))
        } while (more)
        return roms
    }

    private companion object {
        const val PAGE = 500
    }
}
