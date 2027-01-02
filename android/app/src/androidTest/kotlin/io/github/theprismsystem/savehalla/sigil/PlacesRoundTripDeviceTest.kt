package io.github.theprismsystem.savehalla.sigil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nendo.sigil.PosixFileAccess
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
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
            val definition = checkNotNull(DefinitionLoader.loadAll().forPackage(pkg)).below()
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

    /** This definition with the folders of its games below the save root, where a test can write. */
    private fun EmulatorDefinition.below(): EmulatorDefinition {
        val homes = saveFolders?.homes ?: return this
        val moved =
            homes.at.map {
                it.copy(
                    marker = below(it.marker),
                    path = below(it.path),
                    older = it.older?.let(::below),
                    from = null,
                    unless = null,
                )
            }
        return copy(saveFolders = saveFolders?.copy(homes = homes.copy(at = moved)))
    }

    private fun below(path: String) =
        listOf("{volume}/Android/data/{package}/files", "{android_data}/files", "{app_data}/files", "{volume}")
            .fold(path) { at, folder -> at.replace(folder, "{root}") }

    /** [setUp] is the folder and [marker] the file by which an app shows that it has the game. */
    private fun roundTrip(
        pkg: String,
        game: GameIdentity,
        vararg files: String,
        setUp: String? = null,
        marker: String? = null,
    ) {
        val here = File(work, "here")
        setUp?.let { folder -> listOf("here", "there").forEach { File(work, "$it/$folder").mkdirs() } }
        marker?.let { file -> listOf("here", "there").forEach { File(work, "$it/$file").writeText("rom") } }
        files.forEach { File(here, it).apply { parentFile?.mkdirs() }.writeText(it) }
        val unit = File(work, "unit")
        val sent = assertIs<CollectResult.Collected>(collector.collect(request(pkg, here, game), unit))
        val there = File(work, "there").apply { mkdirs() }
        val pulled = restorer.restore(RestoreRequest(request(pkg, there, game), overwriteLocal = false), unit)
        assertIs<RestoreResult.Restored>(pulled, "$pulled")
        val written = there.walkTopDown().filter { it.isFile }.associate { it.relativeTo(there).path to it.readText() }
        assertEquals(files.associateWith { it }, written - listOfNotNull(marker))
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

    private val zelda = GameIdentity("3ds", ID, "00040000/00033500", ID, 0)

    @Test
    fun pocketNative() {
        listOf("PocketNative/", "").forEach { root ->
            clean()
            roundTrip(
                "io.github.pocketnative",
                zelda,
                "${root}saves/$ID/user/savedata/$ID/main",
                "${root}saves/$ID/user/savedata/$ID.format",
                "${root}saves/$ID/user/extdata/0000000000000335/a/b",
                "${root}saves/$ID/user/extdata/0000000000000335.format",
                setUp = "${root}games/$ID",
            )
        }
    }

    @Test
    fun ctrnative() {
        listOf("Zelda/", "").forEach { folder ->
            clean()
            roundTrip(
                "fr.portnatif.ctrnative",
                zelda,
                "${folder}user/savedata/$ID/main",
                "${folder}user/savedata/$ID.format",
                "${folder}user/savedata/$ID.secure",
                "${folder}user/extdata/game/0000000000000335/a/b",
                "${folder}user/extdata/game/0000000000000335.format",
                setUp = "${folder}user/savedata/$ID",
                marker = "${folder}rom.3ds",
            )
        }
    }

    @Test
    fun ctrnativeDropsTheValuesOfTheSaveThatWasReplaced() {
        val pocket = File(work, "pocket")
        File(pocket, "games/$ID").mkdirs()
        File(pocket, "saves/$ID/user/savedata/$ID/main").apply { parentFile?.mkdirs() }.writeText("new")
        val unit = File(work, "unit")
        assertIs<CollectResult.Collected>(collector.collect(request("io.github.pocketnative", pocket, zelda), unit))
        val ctr = File(work, "ctr")
        File(ctr, "Zelda").mkdirs()
        File(ctr, "Zelda/rom.3ds").writeText("rom")
        val save = File(ctr, "Zelda/user/savedata/$ID/main").apply { parentFile?.mkdirs() }
        save.writeText("old")
        val values = File(ctr, "Zelda/user/savedata/$ID.secure").apply { writeText("old") }
        val request = RestoreRequest(request("fr.portnatif.ctrnative", ctr, zelda), overwriteLocal = true)
        val pulled = restorer.restore(request, unit)
        assertIs<RestoreResult.Restored>(pulled, "$pulled")
        assertEquals("new", save.readText())
        assertEquals(false, values.exists())
    }

    @Test
    fun wiids() {
        mapOf(
            "WiiCompiled" to "00010004/524d4350",
            "nsmbw" to "00010000/534d4e45",
            "brawl" to "00010000/52534245",
        ).forEach { (folder, id) ->
            clean()
            val code = id.substringAfter('/').uppercase()
            roundTrip(
                "io.github.maddex712.wiids",
                GameIdentity("wii", code, id, code, 0),
                "$folder/NAND/title/$id/data/banner.bin",
                "$folder/NAND/title/$id/data/save.dat",
                setUp = "$folder/NAND",
            )
        }
    }

    private companion object {
        const val ID = "0004000000033500"
        const val DEPTH = 12
    }
}
