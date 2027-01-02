package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.library.FileHashes
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RomPage
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommPlatform
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.RefreshTimes
import io.github.theprismsystem.savehalla.core.sync.upToDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class CatalogSyncTest {
    private val dir: File = Files.createTempDirectory("catalog").toFile()
    private val requests = Collections.synchronizedList(mutableListOf<Triple<Int, Int, Int>>())

    private fun rom(
        id: Int,
        platform: String,
    ) = CatalogRom(id, "Game $id", "g$id.iso", platform, "T$id", listOf("USA"), null, setOf("%032x".format(id)))

    private inner class FakeRomm(
        private val counts: Map<RommPlatform, Int>,
        private val sendTotal: Boolean = true,
        private val down: Boolean = false,
        private val saved: () -> Set<Int> = { emptySet() },
        private val now: Map<Int, CatalogRom> = emptyMap(),
        private val onRequest: suspend (Int) -> Unit = {},
    ) : CatalogSource {
        override suspend fun platforms(): List<RommPlatform> {
            if (down) throw RommException.Unreachable(IOException("connection refused"))
            return counts.map { (platform, count) -> platform.copy(romCount = count) }
        }

        override suspend fun roms(
            platformId: Int,
            offset: Int,
            limit: Int,
        ): RomPage {
            requests += Triple(platformId, offset, limit)
            onRequest(platformId)
            val platform = counts.keys.single { it.id == platformId }
            val count = counts.getValue(platform)
            val items = (offset until minOf(offset + limit, count)).map { rom(platformId * 10_000 + it, platform.slug) }
            return RomPage(items, if (sendTotal) count else null)
        }

        override suspend fun rom(id: Int): CatalogRom? = now[id]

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

    @Test
    fun rommIsAskedWhetherItsGamesAreStillTheSame() =
        runBlocking {
            val now = mutableMapOf<Int, CatalogRom>()
            val catalogs = CatalogSync(FakeRomm(mapOf(ngc to 20), now = now), store())
            val known = catalogs.refresh(setOf("gamecube")).roms.associateBy { it.id }
            now += known
            assertEquals(true, catalogs.stillHas(setOf(10_000, 10_001)))
            assertEquals(false, catalogs.stillHas(known.keys), "the whole list is quicker to read")
            val game = known.getValue(10_000)
            now[10_000] = game.copy(name = "A better name")
            assertEquals(true, catalogs.stillHas(setOf(10_000)))
            val others =
                listOf(game.copy(titleId = "T9"), game.copy(fsName = "b"), game.copy(platformSlug = "wii"), null)
            others.forEach {
                if (it == null) now -= 10_000 else now[10_000] = it
                assertEquals(false, catalogs.stillHas(setOf(10_000)))
            }
            now[5] = game.copy(id = 5)
            assertEquals(false, catalogs.stillHas(setOf(5)))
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
    fun aClockThatWasAheadDoesNotHoldTheListBack() =
        runBlocking {
            val times = times()
            val catalogs = CatalogSync(FakeRomm(mapOf(ngc to 2)), store())
            catalogs.upToDate(setOf("ngc"), times, START + 30 * DAY, DAY)
            requests.clear()
            catalogs.upToDate(setOf("ngc"), times, START, DAY)
            assertEquals(1, requests.size)
            assertEquals(START, times.read().catalogMs)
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

    private fun times() = JsonFileStore(File(dir, "times.json"), RefreshTimes.serializer()) { RefreshTimes() }

    private val both = setOf("gamecube", "ps2")

    /** Starts [block] and runs it until it has to wait, so the next one started finds its read under way. */
    private fun <T> CoroutineScope.begin(block: suspend CoroutineScope.() -> T) =
        async(start = CoroutineStart.UNDISPATCHED, block = block)

    @Test
    fun syncsAtTheSameTimeReadTheListOnce() =
        runBlocking {
            val reads = CatalogReads()
            val times = times()
            val held = CompletableDeferred<Unit>()
            val romm = FakeRomm(mapOf(ngc to 2, ps2 to 3), onRequest = { held.await() })
            val syncs = List(4) { begin { CatalogSync(romm, store(), reads).upToDate(both, times, START, DAY).size } }
            held.complete(Unit)
            assertEquals(List(4) { 5 }, syncs.awaitAll())
            assertEquals(listOf(1, 2), requests.map { it.first }.sorted())
        }

    @Test
    fun syncsThatWaitedForAFailedReadFailWithIt() =
        runBlocking<Unit> {
            val reads = CatalogReads()
            val times = times()
            val held = CompletableDeferred<Unit>()
            val romm =
                FakeRomm(mapOf(ngc to 2), onRequest = {
                    held.await()
                    throw RommException.Unreachable(IOException("gone"))
                })
            val syncs =
                List(3) {
                    begin {
                        runCatching { CatalogSync(romm, store(), reads).upToDate(setOf("ngc"), times, START, DAY) }
                    }
                }
            held.complete(Unit)
            assertEquals(3, syncs.awaitAll().count { it.exceptionOrNull() is RommException.Unreachable })
            assertEquals(1, requests.size)
            // The next sync asks RomM again.
            assertEquals(
                2,
                CatalogSync(FakeRomm(mapOf(ngc to 2)), store(), reads).upToDate(setOf("ngc"), times, START, DAY).size,
            )
        }

    @Test
    fun aStoppedReadGoesOnFromTheSystemsItFinished() =
        runBlocking {
            var clock = START
            val reads = CatalogReads({ clock })
            val counts = mapOf(ngc to 2, ps2 to 3)
            // The systems are read in order on this one thread, so the first is done when the second fails.
            val stops: suspend (Int) -> Unit = {
                if (it == 2) throw RommException.Unreachable(IOException("gone"))
            }

            suspend fun stopped() {
                assertFailsWith<RommException.Unreachable> {
                    CatalogSync(FakeRomm(counts, onRequest = stops), store(), reads).refresh(both)
                }
                requests.clear()
            }

            suspend fun next(resume: Boolean = true): List<Int> {
                assertEquals(5, CatalogSync(FakeRomm(counts), store(), reads).refresh(both, resume).size)
                return requests.map { it.first }.sorted().also { requests.clear() }
            }
            stopped()
            assertEquals(listOf(2), next())
            // What was used once isn't used again.
            assertEquals(listOf(1, 2), next())
            stopped()
            assertEquals(listOf(1, 2), next(resume = false))
            stopped()
            clock += HOUR
            assertEquals(listOf(1, 2), next())
            stopped()
            reads.forget()
            assertEquals(listOf(1, 2), next())
        }

    @Test
    fun aReadTellsHowFarItIs() =
        runBlocking {
            val seen = Collections.synchronizedList(mutableListOf<CatalogProgress?>())
            val reads = CatalogReads(onProgress = { seen += it })
            CatalogSync(FakeRomm(mapOf(ngc to 1200)), store(), reads).refresh(setOf("ngc"))
            assertEquals(listOf(500, 1000, 1200).map { CatalogProgress(it, 1200) } + null, seen)
            assertEquals(0.5f, CatalogProgress(1, 2).fraction)
            assertEquals(0f, CatalogProgress(0, 0).fraction)
        }

    @Test
    fun aReadAskedForAfreshIsNeverTakenFromTheCopy() =
        runBlocking {
            val times = times()
            val catalogs = CatalogSync(FakeRomm(mapOf(ngc to 2)), store())
            repeat(2) { catalogs.upToDate(setOf("ngc"), times, START, maxAgeMs = 0) }
            assertEquals(2, requests.size)
        }

    @Test
    fun aReadAskedForAfreshAsksRommThoughAnotherFailed() =
        runBlocking {
            val reads = CatalogReads()
            val times = times()
            CatalogSync(FakeRomm(mapOf(ngc to 2)), store(), reads).upToDate(setOf("ngc"), times, START, DAY)
            val held = CompletableDeferred<Unit>()
            val failing =
                FakeRomm(mapOf(ngc to 2), onRequest = {
                    held.await()
                    throw RommException.Unreachable(IOException("gone"))
                })
            val later = START + 2 * DAY
            val sync = begin { CatalogSync(failing, store(), reads).upToDate(setOf("ngc"), times, later, DAY) }
            val upload =
                begin {
                    val romm = FakeRomm(mapOf(ngc to 3))
                    CatalogSync(romm, store(), reads).upToDate(setOf("ngc"), times, later, maxAgeMs = 0)
                }
            held.complete(Unit)
            assertEquals(listOf(2, 3), listOf(sync.await().size, upload.await().size))
        }

    /** RomM's pages for one system, by the number of the request. */
    private fun paged(
        total: Int?,
        vararg pages: List<Int>,
    ) = object : CatalogSource {
        override suspend fun platforms() = listOf(ngc)

        override suspend fun roms(
            platformId: Int,
            offset: Int,
            limit: Int,
        ): RomPage {
            requests += Triple(platformId, offset, limit)
            return RomPage(pages.getOrElse(requests.size - 1) { emptyList() }.map { rom(it, "ngc") }, total)
        }

        override suspend fun rom(id: Int): CatalogRom? = null

        override suspend fun savedRoms(states: Boolean): Set<Int> = emptySet()
    }

    private fun idsOf(source: CatalogSource) =
        runBlocking { CatalogSync(source, store()).refresh(setOf("ngc")).roms.map { it.id } }

    @Test
    fun aGameOnTwoPagesCountsOnce() {
        // RomM got a new game between the two, which moved the third one on.
        assertEquals(listOf(1, 2, 3, 4), idsOf(paged(5, listOf(1, 2, 3), listOf(3, 4))))
        assertEquals(listOf(0, 3), requests.map { it.second })
    }

    @Test
    fun anEmptyPageBeforeTheEndIsAskedForAgain() {
        assertEquals(listOf(1, 2, 3), idsOf(paged(3, listOf(1, 2), emptyList(), listOf(3))))
        assertEquals(listOf(0, 2, 2), requests.map { it.second })
    }

    /** Otherwise no read of this RomM would ever end. */
    @Test
    fun aTotalThatIsNeverReachedEndsTheReadAllTheSame() {
        assertEquals(listOf(1, 2), idsOf(paged(3, listOf(1, 2))))
        assertEquals(3, requests.size)
    }

    @Test
    fun aFailedReadIsToldUntilOneWorks() =
        runBlocking {
            val reads = CatalogReads()
            val times = times()
            val romm = FakeRomm(mapOf(ngc to 2))
            CatalogSync(romm, store(), reads).upToDate(setOf("ngc"), times, START, DAY)
            assertEquals(null, reads.problem.value)
            val down = CatalogSync(FakeRomm(mapOf(ngc to 2), down = true), store(), reads)
            assertEquals(2, down.upToDate(setOf("ngc"), times, START + 2 * DAY, DAY).size)
            assertIs<RommException.Unreachable>(reads.problem.value)
            assertEquals(START, times.read().catalogMs)
            CatalogSync(romm, store(), reads).upToDate(setOf("ngc"), times, START + 2 * DAY, DAY)
            assertEquals(null, reads.problem.value)
        }

    /** It can lack games, which would look missing from RomM. */
    @Test
    fun aListThatCameShortIsReadAgainAfterAnHour() =
        runBlocking {
            val reads = CatalogReads()
            val times = times()
            val store = store()
            val hour = 60L * 60 * 1000
            CatalogSync(paged(3, listOf(1, 2)), store, reads).upToDate(setOf("ngc"), times, START, DAY)
            requests.clear()
            val whole = CatalogSync(paged(3, listOf(1, 2, 3)), store, reads)
            assertEquals(2, whole.upToDate(setOf("ngc"), times, START + hour - 1, DAY).size)
            assertEquals(3, whole.upToDate(setOf("ngc"), times, START + hour, DAY).size)
            assertEquals(START + hour, times.read().catalogMs)
        }
}
