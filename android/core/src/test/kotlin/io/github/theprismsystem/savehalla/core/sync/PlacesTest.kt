package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.Place
import io.github.theprismsystem.savehalla.core.definitions.SaveRootSource
import io.github.theprismsystem.savehalla.core.definitions.Setting
import io.github.theprismsystem.savehalla.core.definitions.SettingFormat
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PlacesTest {
    private val root: File = Files.createTempDirectory("3comp").toFile()
    private val threeComp = DefinitionLoader.loadAll().single { it.id == "3comp" }
    private val profile = "sdmc/Nintendo 3DS/$ZEROS/$ZEROS"
    private val data = "$profile/title/00040000/00055d00/data"
    private val extra = "$profile/extdata/00000000/0000055D"

    @AfterTest
    fun clean() {
        root.deleteRecursively()
    }

    private fun redirects() =
        runBlocking { LocalRootAccess().redirectsFor(threeComp, threeComp.packages.single(), root.path) }

    @Test
    fun aPlaceShowsASaveWhereSigilLooks() {
        // The fixture also has an old copy, a hack of the game and the record of 3comp's own sync. None is its save.
        val fixture = checkNotNull(javaClass.getResource("/fixtures/3comp/files/savedata"))
        File(fixture.toURI()).copyRecursively(root, overwrite = true)
        val access = redirects().over(LocalRootAccess(), root.path)
        val seen =
            runBlocking { access.walk("${root.path}/$profile", 12) }?.entries.orEmpty().filter { !it.isDirectory }
        assertEquals(
            setOf("$data/00000001/main", "$data/00000001.metadata", "$extra/user/a/b", "$extra/metadata"),
            seen.map { "$profile/${it.path}" }.toSet(),
        )
        val text = runBlocking { access.readText("${root.path}/$data/00000001.metadata") }
        assertEquals("$ID/user/savedata/$ID.format", text)
    }

    @Test
    fun aGameWithoutASaveHasAPlace() {
        val run = EmulatorRun("p", threeComp, root.path, emptyList(), emptyMap(), redirects = redirects().folders)
        val game = GameIdentity("3ds", ID, "00040000/00055d00", ID, 0)
        val at = { path: String -> run.pathFor("${root.path}/$path", game) }
        assertEquals("${root.path}/$ID/user/savedata/$ID/main", at("$data/00000001/main"))
        assertEquals("${root.path}/$ID/user/savedata/$ID.format", at("$data/00000001.metadata"))
        assertEquals("${root.path}/$ID/user/extdata/000000000000055D/x", at("$extra/user/x"))
        val other = game.copy(titleId = "short")
        assertEquals("${root.path}/$data/00000001/main", run.pathFor("${root.path}/$data/00000001/main", other))
    }

    @Test
    fun aPlaceIsEitherFixedOrTheGames() {
        val setting = SaveRootSource(Setting("a.ini", SettingFormat.INI, key = "Path", section = "Folders"))
        assertFailsWith<IllegalArgumentException> { Place("saves") }
        assertFailsWith<IllegalArgumentException> { Place("saves", listOf(setting), path = "{root}/{title_id}") }
        assertFailsWith<IllegalArgumentException> { Place("saves", path = "{root}/{title_id}") }
        assertFailsWith<IllegalArgumentException> { Place("saves/{title_id}", listOf(setting)) }
    }

    private companion object {
        const val ID = "0004000000055D00"
        const val ZEROS = "00000000000000000000000000000000"
    }
}
