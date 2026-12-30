package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.library.FileHashes
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RomPage
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommPlatform
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.RefreshTimes
import io.github.theprismsystem.savehalla.core.sync.upToDate
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CatalogSyncTest {
    private val dir: File = Files.createTempDirectory("catalog").toFile()
    private val requests = mutableListOf<Triple<Int, Int, Int>>()

    private fun rom(
        id: Int,
        platform: String,
    ) = CatalogRom(id, "Game $id", "g$id.iso", platform, "T$id", listOf("USA"), null, setOf("%032x".format(id)))

    private inner class FakeRomm(
        private val counts: Map<RommPlatform, Int>,
        private val sendTotal: Boolean = true,
        private val down: Boolean = false,
        private val saved: () -> Set<Int> = { emptySet() },
    ) : CatalogSource {
        override suspend fun platforms(): List<RommPlatform> {
            if (down) throw RommException.Unreachable(IOException("connection refused"))
            return counts.keys.toList()
        }

        override suspend fun roms(
            platformId: Int,
            offset: Int,
            limit: Int,
        ): RomPage {
            requests += Triple(platformId, offset, limit)
            val platform = counts.keys.single { it.id == platformId }
            val count = counts.getValue(platform)
            val items = (offset until minOf(offset + limit, count)).map { rom(platformId * 10_000 + it, platform.slug) }
            return RomPage(items, if (sendTotal) count else null)
        }

        override suspend fun savedRoms(states: Boolean): Set<Int> = saved()
    }

    private val ngc = RommPlatform(1, "ngc", "Nintendo GameCube")
    private val ps2 = RommPlatform(2, "ps2", "PlayStation 2")
    private val snes = RommPlatform(3, "snes", "Super Nintendo")

    @Test
    fun theGamesWithSavesOutliveARefreshAndAFailure() =
        runBlocking {
            var saved: () -> Set<Int> = { setOf(10_000) }
            val catalogs = CatalogSync(FakeRomm(mapOf(ngc to 2), saved = { saved() }), store())
            catalogs.refreshSaved()
            catalogs.refresh(setOf("gamecube"))
            assertEquals(setOf(10_000), catalogs.cached().saved)
            // Without the states, RomM names only some of them.
            saved = { setOf(10_001) }
            catalogs.refreshSaved(states = false)
            assertEquals(setOf(10_000, 10_001), catalogs.cached().saved)
            catalogs.refreshSaved()
            assertEquals(setOf(10_001), catalogs.cached().saved)
            saved = { throw RommException.Unreachable(IOException("down")) }
            catalogs.refreshSaved()
            assertEquals(setOf(10_001), catalogs.cached().saved)
            saved = { throw RommException.Unauthorized() }
            assertFailsWith<RommException.Unauthorized> { catalogs.refreshSaved() }
            Unit
        }

    private companion object {
        const val START = 1_000_000L
        const val HOUR = 60L * 60 * 1000
        const val DAY = 24 * HOUR
    }

    private fun store() = JsonFileStore(File(dir, "catalog.json"), CatalogCache.serializer()) { CatalogCache() }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun newlyWatchedPlatformRefreshesTheCatalog() =
        runBlocking {
            val times = JsonFileStore(File(dir, "times.json"), RefreshTimes.serializer()) { RefreshTimes() }
            val catalogs = CatalogSync(FakeRomm(mapOf(ngc to 2, ps2 to 3)), store())
            assertEquals(2, catalogs.upToDate(setOf("gamecube"), times, START, DAY).size)
            requests.clear()
            // Within the day the same platforms, under any of their names, come from the copy.
            assertEquals(2, catalogs.upToDate(setOf("ngc"), times, START + HOUR, DAY).size)
            assertEquals(emptyList(), requests)
            // A platform the copy wasn't read for, such as a newly watched emulator's, reads RomM the same day.
            assertEquals(5, catalogs.upToDate(setOf("gamecube", "ps2"), times, START + HOUR, DAY).size)
            assertEquals(START + HOUR, times.read().catalogMs)
        }

    @Test
    fun rommDownKeepsTheCopyItHas() =
        runBlocking {
            val times = JsonFileStore(File(dir, "times.json"), RefreshTimes.serializer()) { RefreshTimes() }
            CatalogSync(FakeRomm(mapOf(ngc to 2)), store()).upToDate(setOf("gamecube"), times, START, DAY)
            val down = CatalogSync(FakeRomm(mapOf(ngc to 2), down = true), store())
            assertEquals(2, down.upToDate(setOf("gamecube"), times, START + 2 * DAY, DAY).size)
        }

    @Test
    fun rommDownWithNoCopyFailsInsteadOfFindingNoGames() =
        runBlocking<Unit> {
            val times = JsonFileStore(File(dir, "times.json"), RefreshTimes.serializer()) { RefreshTimes() }
            val down = CatalogSync(FakeRomm(mapOf(ngc to 2), down = true), store())
            // An empty copy would make every game look missing from RomM, and the run end as done.
            assertFailsWith<RommException.Unreachable> { down.upToDate(setOf("gamecube"), times, START, DAY) }
        }

    @Test
    fun readsAllPages() =
        runBlocking {
            val catalog = CatalogSync(FakeRomm(mapOf(ngc to 1200)), store()).refresh(setOf("gamecube"))
            assertEquals(1200, catalog.size)
            assertEquals(listOf(0, 500, 1000), requests.map { it.second })
            assertEquals(setOf(500), requests.map { it.third }.toSet())
        }

    @Test
    fun readsAllPagesWithoutATotal() =
        runBlocking {
            val catalog =
                CatalogSync(
                    FakeRomm(mapOf(ngc to 1000), sendTotal = false),
                    store(),
                ).refresh(setOf("gamecube"))
            assertEquals(1000, catalog.size)
            assertEquals(listOf(0, 500, 1000), requests.map { it.second })
        }

    @Test
    fun onlyRequestedPlatforms() =
        runBlocking {
            val catalog =
                CatalogSync(
                    FakeRomm(mapOf(ngc to 3, ps2 to 2, snes to 4)),
                    store(),
                ).refresh(setOf("gamecube", "ps2"))
            assertEquals(setOf(1, 2), requests.map { it.first }.toSet())
            assertEquals(5, catalog.size)
        }

    @Test
    fun keepsPlatformNames() =
        runBlocking {
            CatalogSync(FakeRomm(mapOf(ngc to 1, ps2 to 1)), store()).refresh(setOf("gamecube"))
            val restarted = CatalogSync(FakeRomm(emptyMap()), store()).cached()
            assertEquals("Nintendo GameCube", restarted.platformName("ngc"))
            assertEquals(null, restarted.platformName("ps2"))
        }

    @Test
    fun cachedSurvivesRestart() =
        runBlocking {
            CatalogSync(FakeRomm(mapOf(ngc to 3)), store()).refresh(setOf("gamecube"))
            val restarted = CatalogSync(FakeRomm(emptyMap()), store()).cached()
            assertEquals(3, restarted.size)
            val first = rom(10_000, "ngc")
            assertEquals(listOf(first), restarted.byHash(FileHashes("x", first.hashes.single(), "y"), "gamecube"))
            assertEquals(listOf(first), restarted.byTitleId("gamecube", "T10000"))
        }

    @Test
    fun cachedIsEmptyBeforeAnyRefresh() {
        assertEquals(0, CatalogSync(FakeRomm(emptyMap()), store()).cached().size)
    }
}
