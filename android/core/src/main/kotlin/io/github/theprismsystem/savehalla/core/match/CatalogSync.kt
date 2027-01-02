package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RomPage
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommException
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

    /** The game RomM has as [id], or null when there is none. */
    suspend fun rom(id: Int): CatalogRom?

    /** The games RomM has a save that syncs with every device of, and with [states], those it has a state of. */
    suspend fun savedRoms(states: Boolean = true): Set<Int>
}

@Serializable
data class CatalogCache(
    val roms: List<CatalogRom> = emptyList(),
    /** RomM's name for each platform slug read. */
    val platforms: Map<String, String> = emptyMap(),
    /** The sigil platform slugs this copy was read for. */
    val wanted: Set<String> = emptySet(),
    /** The games RomM had a save or state of when last asked. */
    val saved: Set<Int> = emptySet(),
)

/** RomM's games as matching reads them. */
fun CatalogCache.catalog(): RommCatalog = RommCatalog(roms, platforms, saved)

/** Whether this copy was read for every one of [platforms], aliases counted. */
fun CatalogCache.covers(platforms: Set<String>): Boolean = platforms.all { PlatformSlugs.anyOf(wanted, it) }

/** Reads RomM's games for the given platforms and keeps the last copy for when RomM can't be reached. */
class CatalogSync(
    private val client: CatalogSource,
    private val store: JsonFileStore<CatalogCache>,
    internal val reads: CatalogReads = CatalogReads(),
) {
    /** [platforms] are sigil platform slugs, such as gamecube or psx. [resume] is as in [CatalogReads.games]. */
    suspend fun refresh(
        platforms: Set<String>,
        resume: Boolean = true,
    ): RommCatalog {
        val wanted = client.platforms().filter { platform -> platforms.any { PlatformSlugs.same(it, platform.slug) } }
        val roms = reads.games(wanted, resume) { platform, count -> allRoms(platform.id, count) }
        val names = wanted.associate { it.slug to it.name }
        store.update { CatalogCache(roms, names, platforms, it.saved) }
        return cached()
    }

    /**
     * Asks RomM which games have saves. If RomM can't say, the last answer stands. Without [states], which
     * can be a long list, those it named before stay.
     */
    suspend fun refreshSaved(states: Boolean = true) {
        try {
            val saved = client.savedRoms(states)
            store.update { it.copy(saved = if (states) saved else saved + it.saved) }
        } catch (e: RommException.Unauthorized) {
            throw e
        } catch (_: RommException) {
            // The saves it named before are still worth finding.
        }
    }

    /**
     * Whether RomM's games [ids] are still those of the last read. After RomM went back to a backup, a scan can give a
     * game the ID that another one had. For more than a few, it is quicker to read the whole list. That also tells of
     * a game that RomM can't show alone.
     */
    suspend fun stillHas(ids: Set<Int>): Boolean {
        val known = store.read().roms.associateBy { it.id }
        return try {
            ids.size <= ASKED_ONE_BY_ONE && ids.all { client.rom(it)?.isGame(known[it]) == true }
        } catch (_: RommException.Http) {
            false
        }
    }

    /** The games that RomM was last known to have a save or state of. */
    val saved: Set<Int> get() = store.read().saved

    /** Whether the last read was for every one of [platforms], aliases counted. */
    fun covers(platforms: Set<String>): Boolean = store.read().covers(platforms)

    fun cached(): RommCatalog = store.read().catalog()

    private suspend fun allRoms(
        platformId: Int,
        count: (Int) -> Unit,
    ): List<CatalogRom> {
        val roms = mutableListOf<CatalogRom>()
        var empty = 0
        var total = 0
        do {
            val page = client.roms(platformId, roms.size, PAGE)
            roms += page.items
            count(page.items.size)
            total = page.total ?: 0
            empty = if (page.items.isEmpty()) empty + 1 else 0
            // Without a total, a page shorter than asked for is the last. One without games before the total is asked
            // for once more. Then the total is taken to be wrong, or no read would ever end.
            val more = page.total?.let { roms.size < it && empty < 2 } ?: (page.items.size == PAGE)
        } while (more)
        if (roms.size < total) reads.isShort = true
        // A game RomM added meanwhile moves the last one of a page to the next.
        return roms.distinctBy { it.id }
    }

    private companion object {
        const val PAGE = 500
        const val ASKED_ONE_BY_ONE = 10
    }
}

private fun CatalogRom.isGame(known: CatalogRom?) =
    known != null && fsName == known.fsName && platformSlug == known.platformSlug && titleId == known.titleId
