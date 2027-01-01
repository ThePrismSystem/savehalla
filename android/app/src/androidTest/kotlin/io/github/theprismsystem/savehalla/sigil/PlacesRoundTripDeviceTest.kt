package io.github.theprismsystem.savehalla.sigil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nendo.sigil.PosixFileAccess
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.redirectsFor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Saves in an emulator's own folder order, out through the real sigil and back to a device that has none. */
@RunWith(AndroidJUnit4::class)
class PlacesRoundTripDeviceTest {
    private val work = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "places")
    private val collector = SigilSaveCollector { PosixFileAccess }
    private val restorer = SigilSaveRestorer { PosixFileAccess }

    @Before
    @After
    fun clean() {
        work.deleteRecursively()
    }

    private fun request(
        pkg: String,
        root: File,
        game: GameIdentity,
    ): CollectRequest =
        runBlocking {
            val definition = checkNotNull(DefinitionLoader.loadAll().forPackage(pkg))
            val redirects = LocalRootAccess().redirectsFor(definition, pkg, root.path)
            val access = redirects.over(LocalRootAccess(), root.path)
            val listing =
                collector.subdirs(definition.layout).flatMap { folder ->
                    val found = access.walk("${root.path}/$folder", DEPTH)?.entries.orEmpty()
                    found.map { "$folder/${it.path}" + if (it.isDirectory) "/" else "" }
                }
            val run = EmulatorRun(pkg, definition, root.path, listing, emptyMap(), redirects = redirects.folders)
            CollectRequest(
                game,
                definition.layout,
                "/roms/Game.3ds",
                root.path,
                listing,
                emptyMap(),
                null,
                null,
                run.redirectsFor(game),
            )
        }

    private fun roundTrip(
        pkg: String,
        game: GameIdentity,
        vararg files: String,
    ) {
        val here = File(work, "here")
        files.forEach { File(here, it).apply { parentFile?.mkdirs() }.writeText(it) }
        val unit = File(work, "unit")
        val sent = assertIs<CollectResult.Collected>(collector.collect(request(pkg, here, game), unit))
        val there = File(work, "there").apply { mkdirs() }
        val pulled = restorer.restore(RestoreRequest(request(pkg, there, game), overwriteLocal = false), unit)
        assertIs<RestoreResult.Restored>(pulled, "$pulled")
        val written = there.walkTopDown().filter { it.isFile }.associate { it.relativeTo(there).path to it.readText() }
        assertEquals(files.associateWith { it }, written)
        val again = assertIs<CollectResult.Collected>(collector.collect(request(pkg, there, game), File(work, "again")))
        assertEquals(sent.contentHash, again.contentHash)
    }

    @Test
    fun threeComp() {
        val id = "0004000000055D00"
        roundTrip(
            "io.github.exaltds",
            GameIdentity("3ds", id, "00040000/00055d00", id, 0),
            "$id/user/savedata/$id/main",
            "$id/user/savedata/$id.format",
            "$id/user/extdata/000000000000055D/a/b",
            "$id/user/extdata/000000000000055D.format",
        )
    }

    private companion object {
        const val DEPTH = 12
    }
}
