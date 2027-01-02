package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** RetroArch's automatic state of a game, which it loads after the save, when another save comes in place. */
class AutoStateTest : RetroArchSyncFixture() {
    private val save get() = File(ra, "saves/mGBA/Quest (USA).srm")
    private val auto get() = File(ra, "states/mGBA/Quest (USA).state.auto")
    private val slot get() = File(ra, "states/mGBA/Quest (USA).state1")
    private val definitions = listOf(dolphin, retroarch)
    private val safety by lazy { safetyIn(File(dir, "safety")) { now } }

    private fun played(config: String = raConfig): File {
        val game = retroArchGame(config = config)
        write("saves/mGBA/Quest (USA).srm", "early", ra)
        write("states/mGBA/Quest (USA).state.auto", "early state", ra)
        write("states/mGBA/Quest (USA).state1", "kept by the player", ra)
        write("states/mGBA/Other.state.auto", "another game", ra)
        raSync()
        return game
    }

    private fun restoreBackup(game: File): RestoreOutcome {
        val sync = glanceSync(definitions)
        val versions = Versions(twoWay().puller, access, { sync.glance(it, access) }, { emptyList() }, { false })
        now += 1
        return runBlocking { versions.restoreCopy(game.path, safety.of(game.path).last(), raPkg) }
    }

    @Test
    fun itGoesToTheBackupOfTheSaveAndComesBackWithIt() {
        val game = played()
        assertEquals(RestoreOutcome.Restored, restore(definitions, raPkg, game, version(9, "mgba")))
        assertFalse(auto.exists())
        assertEquals("kept by the player", slot.readText())
        assertTrue(File(ra, "states/mGBA/Other.state.auto").exists())
        val copy = safety.of(game.path).single()
        assertEquals(listOf(save.name, auto.name), copy.fileNames)

        // A game on the newer save made another one.
        write("states/mGBA/Quest (USA).state.auto", "later state", ra)
        assertEquals(RestoreOutcome.Restored, restoreBackup(game))
        assertEquals("early", save.readText())
        assertEquals("early state", auto.readText())
        assertTrue(
            safety
                .of(game.path)
                .first()
                .folder
                .walk()
                .any { it.isFile && it.readText() == "later state" },
        )
    }

    @Test
    fun itGoesWhenABackupWithoutOneComesBack() {
        val game = played()
        auto.delete()
        restore(definitions, raPkg, game, version(9, "mgba"))
        write("states/mGBA/Quest (USA).state.auto", "later state", ra)
        assertEquals(RestoreOutcome.Restored, restoreBackup(game))
        assertEquals("early", save.readText())
        assertFalse(auto.exists())
    }

    @Test
    fun itStaysWithTheSaveWhenItCannotBeMoved() {
        val game = played()
        val stuck =
            object : SaveRootAccess by access {
                override suspend fun remove(path: String): Unit = throw IOException("busy")
            }
        val sync = glanceSync(definitions)
        val versions = Versions(twoWay().puller, stuck, { sync.glance(it, access) }, { emptyList() }, { false })
        assertIs<RestoreOutcome.Failed>(runBlocking { versions.restore(game.path, version(9, "mgba"), raPkg) })
        assertEquals("early", save.readText())
        assertEquals("early state", auto.readText())
    }

    @Test
    fun itIsLookedForWhereRetroArchSortsIt() {
        val config = raConfig + "sort_savestates_enable = \"false\"\nsort_savestates_by_content_enable = \"true\"\n"
        val game = played(config)
        val here = File(ra, "states/games/Quest (USA).state.auto")
        here.apply { parentFile.mkdirs() }.writeText("early state")
        assertEquals(RestoreOutcome.Restored, restore(definitions, raPkg, game, version(9, "mgba")))
        assertFalse(here.exists())
        assertTrue(auto.exists())
    }

    @Test
    fun theDefinitionNamesItAfterEachDisc() {
        val shipped = DefinitionLoader.loadAll().single { it.id == "retroarch" }
        val disc = { n: Int -> LocalGame("/g/Saga $n.chd", 0, 0, "psx", null, null) }
        val one = GameTarget(disc(1), 1, "/g/Saga 1.chd")
        assertEquals(listOf("Saga 1.state.auto"), shipped.autoStatesOf(one))
        val set = GameTarget(disc(1), 1, "/g/Saga.m3u", otherDiscs = listOf(disc(2)))
        assertEquals(
            listOf("Saga.state.auto", "Saga 1.state.auto", "Saga 2.state.auto"),
            shipped.autoStatesOf(set),
        )
        assertEquals(emptyList(), shipped.copy(states = emptyList()).autoStatesOf(one))
    }
}
