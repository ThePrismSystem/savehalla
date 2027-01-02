package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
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

    /** Closed without a save in the game, so that only the automatic state has the last hours. */
    @Test
    fun theRunSaysWhereItWent() {
        val game = played()
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        answer = CollectResult.Collected("save.srm", "content", SaveChange.UNCHANGED, byteArrayOf(1))
        remoteSaves = listOf(version(9, "mgba", "content"))
        sync(definitions, forPackage = raPkg, twoWay = twoWay())
        records.update { all ->
            all.copy(
                games =
                    all.games.mapValues { (_, record) ->
                        record.copy(
                            contentHash = "content",
                            slot = "autosave",
                            syncedSaveAt = "2026-12-23T10:00:00",
                            syncedLayout = "mgba",
                        )
                    },
            )
        }
        write("states/mGBA/Quest (USA).state.auto", "ten more hours", ra)
        remoteSaves += listOf(version(9, "mgba", "other").copy(id = 71, updatedAt = "2030-01-01T10:00:00Z"))
        val told = assertIs<SyncResult.Ran>(sync(definitions, forPackage = raPkg, twoWay = twoWay())).fallback
        assertFalse(auto.exists())
        assertContains(told.orEmpty(), "Quest (USA)")
        assertContains(told.orEmpty(), "Older saves")
        assertTrue(
            safety
                .of(game.path)
                .first()
                .folder
                .walk()
                .any { it.isFile && it.readText() == "ten more hours" },
        )
        // Once is enough.
        assertEquals(emptySet(), records.read().movedStates)
        assertNull(assertIs<SyncResult.Ran>(sync(definitions, forPackage = raPkg, twoWay = twoWay())).fallback)
    }

    @Test
    fun aRestoreLeavesTheWordToTheNextRun() {
        val game = played()
        restore(definitions, raPkg, game, version(9, "mgba"))
        val key = GameKey(raPkg, game.path)
        assertEquals(setOf(key), records.read().movedStates)
        records.update { it.copy(movedStates = emptySet()) }
        // Nothing is there to move now.
        restoreBackup(game)
        assertEquals(emptySet(), records.read().movedStates)
        restoreBackup(game)
        assertEquals(setOf(key), records.read().movedStates)
    }

    @Test
    fun itStaysWhenRetroArchDoesNotLoadIt() {
        val game = played(raConfig + "savestate_auto_load = \"false\"\n")
        assertEquals(RestoreOutcome.Restored, restore(definitions, raPkg, game, version(9, "mgba")))
        assertEquals("early state", auto.readText())
        assertEquals(emptySet(), records.read().movedStates)
    }

    @Test
    fun theOverrideOfTheCoreSaysWhetherRetroArchLoadsIt() {
        write("config/mGBA/mGBA.cfg", "savestate_auto_load = \"true\"\n", ra)
        val game = played(raConfig + "savestate_auto_load = \"false\"\n")
        assertEquals(RestoreOutcome.Restored, restore(definitions, raPkg, game, version(9, "mgba")))
        assertFalse(auto.exists())
    }

    @Test
    fun aBackupOfOnlyTheStateBringsItBackBesideTheNewerSave() {
        val game = played()
        save.delete()
        assertEquals(RestoreOutcome.Restored, restore(definitions, raPkg, game, version(9, "mgba")))
        assertFalse(auto.exists())
        assertEquals(listOf(auto.name), safety.of(game.path).single().fileNames)
        val pulled = save.readText()
        assertEquals(RestoreOutcome.Restored, restoreBackup(game))
        assertEquals("early state", auto.readText())
        assertEquals(pulled, save.readText())
    }
}
