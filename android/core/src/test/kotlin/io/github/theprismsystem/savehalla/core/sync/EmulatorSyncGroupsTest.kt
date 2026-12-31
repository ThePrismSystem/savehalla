package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.MelonSaves
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.launch.LaunchCheck
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Emulators synced one group of games at a time: RetroArch by core, melonDS by save folder. */
class EmulatorSyncGroupsTest : EmulatorSyncFixture() {
    private val melonPkg = "me.magnum.melondualds"
    private val melonPrefs = File(dir, "melon_preferences.xml")
    private val melon =
        EmulatorDefinition(
            "watermelonds",
            "WatermelonDS",
            listOf(melonPkg),
            "melonds",
            listOf("nds"),
            mapOf("nds" to listOf("nds")),
            listOf(dir.path),
            states = listOf(StateRule("", "^(?<id>.+)\\.ml(?<slot>\\d)$", IdForm.CONTENT_STEM)),
            melonSaves =
                MelonSaves(
                    melonPrefs.path,
                    "use_rom_dir",
                    "sram_dir",
                    "save_file_use_srm_extension",
                    "save_state_location",
                    "rom_search_dirs",
                    File(dir, "elsewhere").path,
                ),
        )

    @Test
    fun melonSavesBesideTheGameAreBackedUp() {
        melonGame()
        write("Kart (USA).sav", under = games)
        write("Kart (USA).ml1", "state", under = games)
        assertEquals(
            SyncResult.Ran(BackupOutcome.Done(2, 0), emptyList()),
            sync(listOf(dolphin, melon), forPackage = melonPkg),
        )
        val request = requests.single()
        assertEquals("melonds", request.layout)
        assertEquals(games.path, request.saveRoot)
        assertTrue("Kart (USA).sav" in request.listing)
        assertEquals(1, states.size)
    }

    @Test
    fun melonGamesWithoutASaveBesideThemStayUnread() {
        melonGame()
        write("Kart (USA).sav", under = games)
        write("Puzzle (USA).nds", under = games)
        write("Quest (USA).7z", under = games)
        sync(listOf(dolphin, melon), forPackage = melonPkg)
        assertEquals(setOf("Kart (USA).nds"), opened.toSet())
    }

    @Test
    fun aMelonStateAloneFindsItsGame() {
        melonGame()
        write("Kart (USA).ml1", "state", under = games)
        sync(listOf(dolphin, melon), forPackage = melonPkg)
        assertEquals(setOf("Kart (USA).nds"), opened.toSet())
        assertEquals(1, states.size)
    }

    @Test
    fun aMelonStateInOtherCaseFindsItsGame() {
        melonGame()
        write("kart (usa).ml1", "state", under = games)
        sync(listOf(dolphin, melon), forPackage = melonPkg)
        assertEquals(1, states.size)
    }

    private fun melonGame(prefs: String? = null): File {
        settings.update { it.copy(watched = setOf(melonPkg)) }
        val library = """<set name="rom_search_dirs"><string>${games.path}</string></set>"""
        melonPrefs.writeText("<map>$library${prefs.orEmpty()}</map>")
        val game = File(games, "Kart (USA).nds").apply { writeText("rom") }
        identities[game.name] = GameIdentity("nds", "AMCE", "AMCE", "AMCE", 0)
        roms += rom(11, "AMCE", platform = "nds")
        return game
    }

    private fun melonSync() = sync(listOf(dolphin, melon), forPackage = melonPkg, twoWay = twoWay())

    @Test
    fun watermelonDsVersionRestoresBesideTheGame() {
        val game = melonGame()
        write("Kart (USA).sav", under = games)
        sync(listOf(dolphin, melon), forPackage = melonPkg)
        val outcome = restore(listOf(dolphin, melon), melonPkg, game, version(11, "melonds"))
        assertEquals(RestoreOutcome.Restored, outcome)
        val request = restored.single().collect
        assertEquals("melonds", request.layout)
        assertEquals(games.path, request.saveRoot)
        assertTrue(kept("Kart (USA).sav"))
        assertEquals("restored", File(games, "Kart (USA).sav").readText())
    }

    @Test
    fun watermelonDsVersionRestoresIntoThePickedFolder() {
        val picked = File(dir, "picked").apply { mkdirs() }
        val game =
            melonGame(
                """<boolean name="use_rom_dir" value="false" />""" +
                    """<set name="sram_dir"><string>${picked.path}</string></set>""" +
                    """<boolean name="save_file_use_srm_extension" value="true" />""",
            )
        write("Kart (USA).srm", under = picked)
        sync(listOf(dolphin, melon), forPackage = melonPkg)
        assertEquals(RestoreOutcome.Restored, restore(listOf(dolphin, melon), melonPkg, game, version(11, "libretro")))
        val request = restored.single().collect
        assertEquals("libretro", request.layout)
        assertEquals(picked.path, request.saveRoot)
        assertEquals("restored", File(picked, "Kart (USA).srm").readText())
        assertFalse(File(games, "Kart (USA).srm").exists())
    }

    @Test
    fun watermelonDsNewerRommSaveIsOffered() {
        val game = melonGame()
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write("Kart (USA).sav", under = games)
        melonSync()
        // Another device saved since.
        remoteSaves = listOf(version(11, "melonds", hash = "theirs"))
        val offer = assertIs<LaunchDecision.Offer>(launchCheck(listOf(dolphin, melon), melonPkg))
        assertEquals(listOf(game.path), offer.games.map { it.target.game.path })
    }

    private fun version(
        romId: Int,
        layout: String,
        hash: String = "older",
    ) = RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", hash, romId, layout, "dev-2")

    private fun restore(
        definitions: List<EmulatorDefinition>,
        pkg: String,
        game: File,
        version: RommSave,
    ): RestoreOutcome {
        val sync = glanceSync(definitions)
        val versions = Versions(twoWay().puller, access, { sync.glance(it, access) }, { emptyList() }, { false })
        return runBlocking { versions.restore(game.path, version, pkg) }
    }

    private fun launchCheck(
        definitions: List<EmulatorDefinition>,
        pkg: String,
    ): LaunchDecision {
        val sync = glanceSync(definitions)
        return runBlocking {
            LaunchCheck(
                saveSource,
                records::read,
                { sync.glance(it, access).seen },
            ).check(pkg, "dev-1")
        }
    }

    /** Whether a safety copy of [name] was kept before the restore. */
    private fun kept(name: String) = File(dir, "safety").walk().any { it.name == name }

    private val raPkg = "com.retroarch.aarch64"
    private val ra = File(dir, "retroarch").apply { mkdirs() }
    private val raData = File(dir, "retroarch-data")
    private val quest = GameIdentity("gba", "AGBQUEST", "AGBQUEST", "AGBQUEST", 0)
    private val retroarch =
        EmulatorDefinition(
            "retroarch",
            "RetroArch",
            listOf(raPkg),
            "libretro",
            listOf("gba"),
            mapOf("gba" to listOf("gba")),
            listOf(ra.path),
            states = listOf(StateRule("", "^(?<id>.+)\\.state(?<slot>\\d*)$", IdForm.CONTENT_STEM)),
            perCore = true,
        )
    private val raConfig =
        "content_history_directory = \"${raData.path}\"\n" +
            "libretro_info_path = \"${raData.path}/info\"\n"
    private val webdav = "cloud_sync_enable = \"true\"\ncloud_sync_driver = \"webdav\"\n"

    private fun retroArchGame(
        history: Boolean = true,
        config: String = raConfig,
    ): File {
        settings.update { it.copy(watched = setOf(raPkg), serverUrl = "https://romm.example") }
        val game = File(games, "Quest (USA).gba").apply { writeText("rom") }
        identities[game.name] = quest
        roms += rom(9, "AGBQUEST", platform = "gba")
        write("retroarch.cfg", config, ra)
        File(raData, "info/mgba_libretro.info").apply { parentFile.mkdirs() }.writeText("corename = \"mGBA\"\n")
        if (history) {
            File(raData, "content_history.lpl")
                .writeText(
                    "{\"items\":[{\"path\":\"${game.path}\",\"core_path\":\"/cores/mgba_libretro_android.so\"}]}",
                )
        }
        return game
    }

    private fun raSync() = sync(listOf(dolphin, retroarch), forPackage = raPkg)

    @Test
    fun twoFilesOfOneRommGameInTwoCoresWaitForThePlayer() {
        val game = retroArchGame()
        val copy = File(games, "Quest (Europe).gba").apply { writeText("rom 2") }
        identities[copy.name] = quest
        File(raData, "info/vba_libretro.info").writeText("corename = \"VBA\"\n")
        File(raData, "content_history.lpl").writeText(
            "{\"items\":[{\"path\":\"${game.path}\",\"core_path\":\"/cores/mgba_libretro_android.so\"}," +
                "{\"path\":\"${copy.path}\",\"core_path\":\"/cores/vba_libretro_android.so\"}]}",
        )
        write("saves/mGBA/Quest (USA).srm", under = ra)
        write("saves/VBA/Quest (Europe).srm", "another", under = ra)
        val result = assertIs<SyncResult.Ran>(raSync())
        assertEquals(setOf(game.path, copy.path), result.needsAnswer.toSet())
        assertEquals(emptyList(), saves)
        assertEquals(
            emptyList(),
            runBlocking { glanceSync(listOf(dolphin, retroarch)).glance(raPkg, access).seen }.flatMap { it.targets },
        )
        stores.answers.update { it.insteadOfOthers(copy.path, 9) }
        raSync()
        assertEquals(listOf(copy.path), requests.map { it.contentPath })
    }

    @Test
    fun retroArchFoldersOnTwoVolumesSyncBothWays() {
        // Android lets no app list /storage, which is all the two folders have in common.
        val storage = File(raData, "storage")
        val states = File(storage, "emulated/states").apply { mkdirs() }
        val folders = "savefile_directory = \"$storage/card/saves\"\nsavestate_directory = \"$states\"\n"
        val game = retroArchGame(config = raConfig + folders)
        write("card/saves/mGBA/Quest (USA).srm", under = storage)
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        assertTrue(storage.setReadable(false))
        try {
            val first =
                assertIs<SyncResult.Ran>(sync(listOf(dolphin, retroarch), forPackage = raPkg, twoWay = twoWay()))
            assertEquals(null, first.fallback)
            assertEquals(1, saves.size)
            remoteSaves = listOf(version(9, "mgba", hash = "theirs"))
            val offer = assertIs<LaunchDecision.Offer>(launchCheck(listOf(dolphin, retroarch), raPkg))
            assertEquals(listOf(game.path), offer.games.map { it.target.game.path })
        } finally {
            storage.setReadable(true)
        }
    }

    @Test
    fun retroArchVersionRestoresIntoTheCoreFolder() {
        val game = retroArchGame()
        write("saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(RestoreOutcome.Restored, restore(listOf(dolphin, retroarch), raPkg, game, version(9, "mgba")))
        val request = restored.single().collect
        assertEquals("mgba", request.layout)
        assertEquals("${ra.path}/saves/mGBA", request.saveRoot)
        assertTrue(kept("Quest (USA).srm"))
        assertEquals("restored", File(ra, "saves/mGBA/Quest (USA).srm").readText())
    }

    @Test
    fun retroArchNewerRommSaveIsOffered() {
        val game = retroArchGame()
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write("saves/mGBA/Quest (USA).srm", under = ra)
        sync(listOf(dolphin, retroarch), forPackage = raPkg, twoWay = twoWay())
        remoteSaves = listOf(version(9, "mgba", hash = "theirs"))
        val offer = assertIs<LaunchDecision.Offer>(launchCheck(listOf(dolphin, retroarch), raPkg))
        assertEquals(listOf(game.path), offer.games.map { it.target.game.path })
    }

    @Test
    fun retroArchSyncingWithThisRommHasNoLaunchCheck() {
        retroArchGame(config = raConfig + webdav + "webdav_url = \"https://romm.example/api/sync/retroarch/\"\n")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        remoteSaves = listOf(version(9, "mgba", hash = "theirs"))
        assertEquals(LaunchDecision.Resume, launchCheck(listOf(dolphin, retroarch), raPkg))
    }

    @Test
    fun retroArchSyncingWithThisRommIsSkipped() {
        retroArchGame(config = raConfig + webdav + "webdav_url = \"https://romm.example/api/sync/retroarch/\"\n")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        assertEquals(SyncResult.Skipped(SkipReason.SYNCS_ITSELF), raSync())
        assertEquals(setOf(raPkg), records.read().ownSync)
        assertEquals(emptyList(), saves)
    }

    @Test
    fun syncToAnotherServerIsIgnored() {
        retroArchGame(config = raConfig + webdav + "webdav_url = \"https://other.example/api/sync/retroarch/\"\n")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), raSync())
        assertEquals(emptySet(), records.read().ownSync)
    }

    @Test
    fun gameUsesItsCoresLayout() {
        retroArchGame()
        write("saves/mGBA/Quest (USA).srm", under = ra)
        write("saves/mGBA/Quest (USA) II.srm", under = ra)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), raSync())
        val request = requests.single()
        assertEquals("mgba", request.layout)
        assertEquals("${ra.path}/saves/mGBA", request.saveRoot)
        assertEquals(setOf("Quest (USA).srm", "Quest (USA) II.srm"), request.listing.toSet())
        assertEquals("mgba", saves.single().emulator)
    }

    @Test
    fun gameWithoutACoreIsNoted() {
        val game = retroArchGame(history = false)
        write("saves/mGBA/Quest (USA).srm", under = ra)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList()), raSync())
        assertEquals(setOf(GameKey(raPkg, game.path)), records.read().noCore)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun retroArchWithoutItsConfigWaitsForACore() {
        val game = retroArchGame()
        File(ra, "retroarch.cfg").delete()
        write("saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(setOf(GameKey(raPkg, game.path)), records.read().noCore)
    }

    @Test
    fun coreWithoutAnInfoFileWaits() {
        val game = retroArchGame()
        File(raData, "info/mgba_libretro.info").delete()
        write("saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(setOf(GameKey(raPkg, game.path)), records.read().noCore)
        assertEquals(mapOf(GameKey(raPkg, game.path) to LeftOut.NO_CORE_INFO), records.read().leftOut)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun playlistsNameCoresTheHistoryDoesnt() {
        val playlists = File(raData, "playlists")
        val game = retroArchGame(history = false, config = raConfig + "playlist_directory = \"${playlists.path}\"\n")
        File(playlists, "builds").mkdirs()
        File(playlists, "notes.txt").writeText("not a playlist")
        File(playlists, "Nintendo - Game Boy Advance.lpl")
            .writeText("{\"items\":[{\"path\":\"${game.path}\",\"core_path\":\"/cores/mgba_libretro_android.so\"}]}")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), raSync())
        assertEquals("mgba", requests.single().layout)
    }

    @Test
    fun savesBesideStatesInOneFolderAreBackedUp() {
        val both = File(ra, "both")
        retroArchGame(
            config = raConfig + "savefile_directory = \"${both.path}\"\nsavestate_directory = \"${both.path}\"\n",
        )
        write("both/mGBA/Quest (USA).srm", under = ra)
        write("both/mGBA/Quest (USA).state1", under = ra)
        // The save and the state.
        assertEquals(SyncResult.Ran(BackupOutcome.Done(2, 0), emptyList()), raSync())
        assertEquals("${both.path}/mGBA", requests.single().saveRoot)
        assertEquals("mgba", saves.single().emulator)
        assertEquals("mgba", states.single().emulator)
    }

    @Test
    fun signedOutCoreStopsTheRun() {
        val quest = retroArchGame()
        val puzzle = File(games, "Puzzle (USA).gba").apply { writeText("rom 2") }
        identities[puzzle.name] = GameIdentity("gba", "AGBPUZL", "AGBPUZL", "AGBPUZL", 0)
        roms += rom(10, "AGBPUZL", platform = "gba")
        File(raData, "info/gpsp_libretro.info").writeText("corename = \"gpSP\"\n")
        val played =
            listOf(quest to "mgba", puzzle to "gpsp").joinToString(",") { (game, core) ->
                "{\"path\":\"${game.path}\",\"core_path\":\"/cores/${core}_libretro_android.so\"}"
            }
        File(raData, "content_history.lpl").writeText("{\"items\":[$played]}")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        write("saves/gpSP/Puzzle (USA).srm", under = ra)
        uploadFailure = RommException.Unauthorized()
        assertEquals(BackupOutcome.SignedOut, assertIs<SyncResult.Ran>(raSync()).outcome)
        // The other core would only meet the same refusal.
        assertEquals(1, requests.size)
    }

    @Test
    fun twoWayPullRestoresIntoTheCoreFolder() {
        retroArchGame()
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write("states/mGBA/Quest (USA).state1", "here", under = ra)
        sync(listOf(dolphin, retroarch), forPackage = raPkg, twoWay = twoWay())
        assertEquals(1, states.size)
        // Another device saved over slot 1 since.
        remoteStates =
            listOf(RommState(5, "Quest (USA).state1", "2026-12-23T10:00:00", 9, fakeStateHash(5), "mgba", "dev-2"))
        states.clear()
        sync(listOf(dolphin, retroarch), forPackage = raPkg, twoWay = twoWay())
        assertEquals("state 5", File(ra, "states/mGBA/Quest (USA).state1").readText())
        assertEquals(emptyList(), states)
    }

    @Test
    fun retroArchStatesAreFoundByTheRomsName() {
        retroArchGame()
        write("states/mGBA/Quest (USA).state1", under = ra)
        write("states/mGBA/Quest (USA) II.state2", under = ra)
        raSync()
        assertEquals("mgba", states.single().emulator)
    }

    @Test
    fun retroArchGameOverrideWins() {
        retroArchGame()
        // Core, then content folder, then game: RetroArch loads them in that order, the game's last.
        write("config/mGBA/mGBA.cfg", "savefile_directory = \"${ra.path}/core-saves\"\n", ra)
        write("config/mGBA/games.cfg", "savefile_directory = \"${ra.path}/folder-saves\"\n", ra)
        write(
            "config/mGBA/Quest (USA).cfg",
            "savefile_directory = \"${ra.path}/game-saves\"\nsort_savefiles_enable = \"false\"\n",
            ra,
        )
        write("game-saves/Quest (USA).srm", under = ra)
        raSync()
        assertEquals("${ra.path}/game-saves", requests.single().saveRoot)
    }

    @Test
    fun retroArchContentFolderOverrideMovesItsGamesSaves() {
        retroArchGame()
        write("config/mGBA/mGBA.cfg", "savefile_directory = \"${ra.path}/core-saves\"\n", ra)
        write("config/mGBA/games.cfg", "savefile_directory = \"${ra.path}/folder-saves\"\n", ra)
        write("folder-saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals("${ra.path}/folder-saves/mGBA", requests.single().saveRoot)
    }

    @Test
    fun retroArchOverridesComeFromItsConfigFolderSetting() {
        retroArchGame(config = raConfig + "rgui_config_directory = \"${ra.path}/my-config\"\n")
        write("my-config/mGBA/mGBA.cfg", "savefile_directory = \"${ra.path}/core-saves\"\n", ra)
        write("core-saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals("${ra.path}/core-saves/mGBA", requests.single().saveRoot)
    }

    @Test
    fun aHistoryThatCantBeReadIsSaid() {
        val game = retroArchGame(history = false)
        val key = GameKey(raPkg, game.path)
        val history = File(raData, "content_history.lpl").apply { writeText("{cut") }
        write("saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(mapOf(key to LeftOut.HISTORY_UNREADABLE), records.read().leftOut)
        history.delete()
        raSync()
        // Never played, which playing it fixes.
        assertEquals(emptyMap(), records.read().leftOut)
        assertEquals(setOf(key), records.read().noCore)
    }

    @Test
    fun aRunCutOffBetweenCoresKeepsNoCoresFolderAsTheSaveRoot() {
        val game = retroArchGame()
        write("saves/mGBA/Quest (USA).srm", under = ra)
        var waits = 0
        // The first core has synced when the helper goes away during the second's wait.
        onSleep = { helperGone = ++waits == 2 }
        val other = File(games, "Other (USA).gba").apply { writeText("rom 2") }
        identities[other.name] = quest.copy(titleId = "AGBOTHER", saveId = "AGBOTHER")
        roms += rom(10, "AGBOTHER", platform = "gba")
        File(raData, "content_history.lpl").writeText(
            """{"items":[{"path":"${game.path}","core_path":"/cores/mgba_libretro_android.so"},""" +
                """{"path":"${other.path}","core_path":"/cores/vba_next_libretro_android.so"}]}""",
        )
        File(raData, "info/vba_next_libretro.info").writeText("corename = \"VBA Next\"\n")
        write("saves/VBA Next/Other (USA).srm", under = ra)
        raSync()
        assertEquals(2, waits)
        assertEquals(null, records.read().saveRoots[raPkg])
    }

    @Test
    fun aGameWithoutACoreIsLeftAloneWhileItHasNoSave() {
        retroArchGame(history = false)
        write("saves/mGBA/Another.srm", under = ra)
        write("saves/mGBA/Quest (USA).png", under = ra)
        raSync()
        assertEquals(emptySet(), records.read().noCore)
        write("states/mGBA/Quest (USA).state1", under = ra)
        raSync()
        assertEquals(1, records.read().noCore.size)
    }

    @Test
    fun retroArchGamesWithoutASaveBesideThemStayUnread() {
        val beside = "savefiles_in_content_dir = \"true\"\nsort_savefiles_enable = \"false\"\n"
        retroArchGame(config = raConfig + beside)
        write("Quest (USA).srm", under = games)
        write("Other (USA).gba", under = games)
        val items =
            listOf("Quest (USA).gba", "Other (USA).gba").joinToString(",") {
                """{"path":"${games.path}/$it","core_path":"/cores/mgba_libretro_android.so"}"""
            }
        File(raData, "content_history.lpl").writeText("""{"items":[$items]}""")
        raSync()
        assertEquals(setOf("Quest (USA).gba"), opened.toSet())
    }

    @Test
    fun aGameWithoutACoreIsFoundByTheSaveBesideIt() {
        val game = retroArchGame(history = false, config = raConfig + "savefiles_in_content_dir = \"true\"\n")
        write("Quest (USA).srm", under = games)
        raSync()
        assertEquals(setOf(GameKey(raPkg, game.path)), records.read().noCore)
    }

    private val cores = File(raData, "cores")
    private val withCores = raConfig + "libretro_directory = \"${cores.path}\"\n"

    private fun installCore(
        name: String,
        library: String,
        systems: String = "Nintendo - Game Boy|Nintendo - Game Boy Advance",
    ) {
        File(cores, "${name}_libretro_android.so").apply { parentFile.mkdirs() }.writeText("core")
        File(raData, "info/${name}_libretro.info").writeText("corename = \"$library\"\ndatabase = \"$systems\"\n")
    }

    @Test
    fun theFolderOfASaveNamesItsCore() {
        retroArchGame(history = false, config = withCores)
        installCore("mgba", "mGBA")
        installCore("gpsp", "gpSP")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), raSync())
        assertEquals("mgba", requests.single().layout)
        assertEquals("${ra.path}/saves/mGBA", requests.single().saveRoot)
        assertEquals(emptySet(), records.read().noCore)
    }

    @Test
    fun theNewestOfTwoCoresSavesCounts() {
        retroArchGame(history = false, config = withCores)
        installCore("mgba", "mGBA")
        installCore("gpsp", "gpSP")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        write("saves/gpSP/Quest (USA).srm", under = ra)
        File(ra, "saves/mGBA/Quest (USA).srm").setLastModified(1_000)
        raSync()
        assertEquals("gpsp", requests.single().layout)
    }

    @Test
    fun aSaveInTheFolderOfACoreThatIsGoneWaits() {
        val game = retroArchGame(history = false, config = withCores)
        installCore("mgba", "mGBA")
        write("saves/VBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(setOf(GameKey(raPkg, game.path)), records.read().noCore)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun withoutCoreFoldersTheOnlyCoreForTheSystemCounts() {
        val game = retroArchGame(history = false, config = withCores + "sort_savefiles_enable = \"false\"\n")
        installCore("mgba", "mGBA")
        installCore("snes9x", "Snes9x", "Nintendo - Super Nintendo Entertainment System")
        write("saves/Quest (USA).srm", under = ra)
        raSync()
        assertEquals("mgba", requests.single().layout)
        installCore("gpsp", "gpSP")
        requests.clear()
        write("saves/Quest (USA).srm", "a longer save", under = ra)
        raSync()
        assertEquals(setOf(GameKey(raPkg, game.path)), records.read().noCore)
        assertEquals(emptyList(), requests)
    }

    /** The save in RomM comes down to the one core that can play the game. */
    @Test
    fun aGameThatWasNeverPlayedHereRestoresToTheOnlyCore() {
        val game = retroArchGame(history = false, config = withCores)
        installCore("mgba", "mGBA")
        roms = mutableListOf(rom(9, "AGBQUEST", platform = "gba").copy(name = "Quest"))
        remoteSaves = listOf(version(9, "mgba"))
        raSync()
        assertEquals(emptySet(), records.read().noCore)
        assertEquals(RestoreOutcome.Restored, restore(listOf(dolphin, retroarch), raPkg, game, version(9, "mgba")))
        assertEquals("restored", File(ra, "saves/mGBA/Quest (USA).srm").readText())
    }

    /** Only the history tells what the file in the archive is called, which names the save. */
    @Test
    fun aGameInAnArchiveWaitsToBePlayed() {
        val zipped = retroarch.copy(extensions = mapOf("gba" to listOf("gba", "zip")))
        val game = retroArchGame(history = false, config = withCores)
        val archive = File(games, "Quest (USA).zip").apply { writeText("zip") }
        game.delete()
        identities[archive.name] = quest
        installCore("mgba", "mGBA")
        remoteSaves = listOf(version(9, "mgba"))
        val twoWaySync = { sync(listOf(dolphin, zipped), forPackage = raPkg, twoWay = twoWay()) }
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        twoWaySync()
        twoWaySync()
        assertEquals(setOf(GameKey(raPkg, archive.path)), records.read().noCore)
        // In Back up only, nothing waits for the core.
        settings.update { it.copy(mode = SyncMode.BACKUP_ONLY) }
        twoWaySync()
        assertEquals(emptySet(), records.read().noCore)
    }

    @Test
    fun aRecordSaysWhereTheSaveAndTheStatesAre() {
        val game = retroArchGame()
        write("saves/mGBA/Quest (USA).srm", under = ra)
        write("states/mGBA/Quest (USA).state1", under = ra)
        raSync()
        val record = records.read().games.getValue(GameKey(raPkg, game.path))
        assertEquals(listOf("${ra.path}/saves/mGBA/Quest (USA).srm"), record.savePlaces)
        assertEquals(
            "${ra.path}/states/mGBA",
            record.states.values
                .single()
                .folder,
        )
    }

    /** A core whose info file is missing, or says too little, is no guess. */
    @Test
    fun coresThatDontSayWhatTheyPlayAreLeftOut() {
        retroArchGame(history = false, config = withCores)
        installCore("mgba", "mGBA")
        File(cores, "unknown_libretro_android.so").writeText("core")
        File(cores, "nameless_libretro_android.so").writeText("core")
        File(cores, "notes.txt").writeText("no core")
        File(raData, "info/nameless_libretro.info").writeText("database = \"Nintendo - Game Boy Advance\"\n")
        File(cores, "silent_libretro_android.so").writeText("core")
        File(raData, "info/silent_libretro.info").writeText("corename = \"Silent\"\n")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals("mgba", requests.single().layout)
    }
}
