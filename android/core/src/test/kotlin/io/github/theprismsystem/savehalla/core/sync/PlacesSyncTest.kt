package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.GameHome
import io.github.theprismsystem.savehalla.core.definitions.SaveFolders
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Two-way sync with an emulator that has a folder order of its own, 3comp, and with one that has a folder per game. */
class PlacesSyncTest : EmulatorSyncFixture() {
    private val app = "io.github.exaltds"
    private val threeComp = DefinitionLoader.loadAll().single { it.id == "3comp" }.copy(saveRoot = listOf(root.path))
    private val cart = File(games, "Cart.3ds").apply { writeText("cart") }
    private val save = File(root, "$ID/user/savedata/$ID/main")
    private val record get() = records.read().games.getValue(GameKey(app, cart.path))

    private fun pull(vararg saves: RommSave) {
        remoteSaves = saves.toList()
        sync(listOf(threeComp), forPackage = app, twoWay = twoWay())
    }

    @Test
    fun aFirstPulledSaveIsKnownAfterwards() {
        identities[cart.name] = GameIdentity("3ds", ID, "00040000/00055d00", ID, 0)
        roms = mutableListOf(rom(7, ID, "3ds"))
        settings.update { it.copy(mode = SyncMode.TWO_WAY, watched = setOf(app)) }
        val first = RommSave(40, "s.zip", Settings.SHARED_SLOT, "2027-01-01T00:00:00Z", null, 7, "azahar", "other")
        pull(first)
        assertEquals("restored", save.readText())
        assertEquals(setOf("$CONSOLE/title/00040000/00055d00/data/00000001/main"), record.snapshot.keys)
        assertEquals(setOf("${save.parent}"), record.saveFolders)
        // The save here is the one that came down, so a newer one replaces it without a question.
        save.writeText("restored")
        save.setLastModified(
            record.snapshot.values
                .single()
                .mtimeMs,
        )
        pull(first, first.copy(id = 41, updatedAt = "2027-01-01T01:00:00Z"))
        assertEquals(2, restored.size)
        assertEquals(emptyMap(), records.read().conflicts)
    }

    @Test
    fun aSaveComesDownToAGameThatTheAppHasSetUp() {
        val pocket = "io.github.pocketnative"
        val shipped = DefinitionLoader.loadAll().single { it.id == "pocket-native" }
        val homes = checkNotNull(shipped.saveFolders?.homes)
        val here = GameHome("{root}/games/{title_id}", "{root}/saves/{title_id}/user")
        val native =
            shipped.copy(
                saveRoot = listOf(root.path),
                saveFolders = SaveFolders(homes = homes.copy(at = listOf(here))),
            )
        identities[cart.name] = GameIdentity("3ds", ID, "00040000/00055d00", ID, 0)
        roms = mutableListOf(rom(7, ID, "3ds"))
        settings.update { it.copy(mode = SyncMode.TWO_WAY, watched = setOf(pocket)) }
        remoteSaves =
            listOf(RommSave(40, "s.zip", Settings.SHARED_SLOT, "2027-01-01T00:00:00Z", null, 7, "azahar", "other"))
        sync(listOf(native), forPackage = pocket, twoWay = twoWay())
        assertEquals(emptyList(), root.walkTopDown().filter { it.isFile }.toList())
        File(root, "games/$ID/title.so").apply { parentFile?.mkdirs() }.writeText("build")
        sync(listOf(native), forPackage = pocket, twoWay = twoWay())
        assertEquals("restored", File(root, "saves/$ID/user/savedata/$ID/main").readText())
    }

    private companion object {
        const val ID = "0004000000055D00"
    }
}
