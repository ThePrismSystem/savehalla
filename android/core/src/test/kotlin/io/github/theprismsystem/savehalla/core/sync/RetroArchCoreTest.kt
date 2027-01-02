package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.openCoreQuestions
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreChoice
import io.github.theprismsystem.savehalla.core.retroarch.InstalledCore
import io.github.theprismsystem.savehalla.core.retroarch.isFor
import io.github.theprismsystem.savehalla.core.retroarch.withCore
import io.github.theprismsystem.savehalla.core.retroarch.withoutCore
import io.github.theprismsystem.savehalla.core.retroarch.withoutCoreQuestion
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which core plays a RetroArch game that no history or playlist names. */
class RetroArchCoreTest : RetroArchSyncFixture() {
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

    /** An older save of another core isn't the one the player last made. */
    @Test
    fun aNewerSaveOfACoreThatIsGoneIsNotPassedOver() {
        val game = retroArchGame(history = false, config = withCores)
        installCore("mgba", "mGBA")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        write("saves/VBA/Quest (USA).srm", "newer", under = ra)
        File(ra, "saves/mGBA/Quest (USA).srm").setLastModified(1_000)
        raSync()
        assertEquals(setOf(GameKey(raPkg, game.path)), records.read().noCore)
        assertEquals(emptyList(), requests)
    }

    /** One core's folder holds both games' saves under one name, so nothing tells whose it is. */
    @Test
    fun aSaveThatCouldBeAnotherGamesWaits() {
        val game = retroArchGame(history = false, config = withCores)
        installCore("mgba", "mGBA")
        File(games, "Quest (USA).gb").writeText("another game")
        identities["Quest (USA).gb"] = GameIdentity("gb", "DMGQUEST", "DMGQUEST", "DMGQUEST", 0)
        write("saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertTrue(GameKey(raPkg, game.path) in records.read().noCore)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aNamesakeOnASystemTheCoreDoesntPlayChangesNothing() {
        retroArchGame(history = false, config = withCores)
        installCore("mgba", "mGBA")
        File(games, "Quest (USA).n64").writeText("another game")
        identities["Quest (USA).n64"] = GameIdentity("n64", "NQUE", "NQUE", "NQUE", 0)
        write("saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals("mgba", requests.single().layout)
    }

    /** RetroArch keeps how long each game was played in each core. */
    @Test
    fun aPlayTimeLogNamesTheCore() {
        retroArchGame(history = false, config = withCores + "sort_savefiles_enable = \"false\"\n")
        installCore("mgba", "mGBA")
        installCore("gpsp", "gpSP")
        write("saves/Quest (USA).srm", under = ra)
        write("playlists/logs/mGBA/Quest (USA).lrtl", under = ra)
        write("playlists/logs/gpSP/Quest (USA).lrtl", under = ra)
        write("playlists/logs/gpSP/Another.lrtl", under = ra)
        File(ra, "playlists/logs/mGBA/Quest (USA).lrtl").setLastModified(1_000)
        raSync()
        assertEquals("gpsp", requests.single().layout)
    }

    private fun playlist(
        game: File,
        core: String,
    ) = write(
        "playlists/Games.lpl",
        "{\"default_core_path\":\"/cores/${core}_libretro_android.so\",\"items\":[{\"path\":\"${game.path}\"}]}",
        ra,
    )

    /** The player used gpSP before the history began, and mGBA is the playlist's core. */
    @Test
    fun aSaveInTheFolderOfAnotherCoreThanThePlaylistsIsFound() {
        val game = retroArchGame(history = false, config = withCores)
        twoCores()
        playlist(game, "mgba")
        write("saves/gpSP/Quest (USA).srm", under = ra)
        raSync()
        assertEquals("gpsp", requests.single().layout)
    }

    @Test
    fun aSaveOfThePlaylistsCoreCountsOlderOrNot() {
        val game = retroArchGame(history = false, config = withCores)
        twoCores()
        playlist(game, "mgba")
        write("saves/gpSP/Quest (USA).srm", under = ra)
        write("saves/mGBA/Quest (USA).srm", under = ra)
        File(ra, "saves/mGBA/Quest (USA).srm").setLastModified(1_000)
        raSync()
        assertEquals("mgba", requests.single().layout)
    }

    @Test
    fun withoutCoreFoldersThePlaylistsCoreCounts() {
        val game = retroArchGame(history = false, config = withCores + "sort_savefiles_enable = \"false\"\n")
        twoCores()
        playlist(game, "mgba")
        write("saves/Quest (USA).srm", under = ra)
        raSync()
        assertEquals("mgba", requests.single().layout)
    }

    /** The name of the game in the zip names the save, and the scan of the library has read it. */
    @Test
    fun aSaveNamedAfterTheGameInAZipIsFound() {
        val zipped = retroarch.copy(zipped = listOf("gba"))
        val game = retroArchGame(history = false, config = withCores)
        val archive = File(games, "collection.zip")
        ZipOutputStream(archive.outputStream()).use {
            it.putNextEntry(ZipEntry(game.name))
            it.write("rom".toByteArray())
        }
        game.delete()
        roms = mutableListOf(rom(9, null, "gba", setOf(FileHasher.hash(archive).sha1)).copy(name = "collection"))
        stores.answers.update { it.with(archive.path, 9) }
        installCore("mgba", "mGBA")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        val run = { sync(listOf(dolphin, zipped), forPackage = raPkg) }
        run()
        assertEquals("${games.path}/Quest (USA).gba", requests.single().contentPath)
        assertEquals(emptyList(), records.read().savesWithoutGame[raPkg].orEmpty())
        // An index of an older version lacks the name, and the next scan adds it.
        library.update { index -> index.copy(games = index.games.map { it.copy(inside = null) }) }
        now += DAY
        run()
        assertEquals(
            "Quest (USA).gba",
            library
                .read()
                .games
                .single { it.path == archive.path }
                .inside,
        )
    }

    @Test
    fun savesOfGamesThatAreNotInTheLibraryAreNoted() {
        retroArchGame()
        write("saves/mGBA/Quest (USA).srm", under = ra)
        write("saves/mGBA/Other (Europe).srm", under = ra)
        write("saves/Snes9x/Mario.srm", under = ra)
        write("saves/mGBA/Empty.srm", "", ra)
        write("saves/Flycast/vmu_save_A1.bin", under = ra)
        write("saves/mGBA/notes.txt", under = ra)
        raSync()
        assertEquals(mapOf(raPkg to listOf("Mario", "Other (Europe)")), records.read().savesWithoutGame)
        File(ra, "saves/mGBA/Other (Europe).srm").delete()
        File(ra, "saves/Snes9x").deleteRecursively()
        raSync()
        assertEquals(emptyMap(), records.read().savesWithoutGame)
    }

    /** Beside the games, a disc's tracks and patches look like saves. */
    @Test
    fun besideTheGamesNoSaveIsNoted() {
        val game = retroArchGame(config = raConfig + "savefiles_in_content_dir = \"true\"\n")
        File(game.parentFile, "Mario.srm").writeText("save")
        raSync()
        assertEquals(emptyMap(), records.read().savesWithoutGame)
    }

    /** SaveHalla doesn't sync the other game's system, but RetroArch lists that it was played. */
    @Test
    fun withoutCoreFoldersAGameOfAnySystemCouldOwnTheSave() {
        val game = retroArchGame(history = false, config = withCores + "sort_savefiles_enable = \"false\"\n")
        installCore("mgba", "mGBA")
        File(raData, "content_history.lpl").writeText(
            "{\"items\":[{\"path\":\"/roms/Quest (USA).sfc\",\"core_path\":\"/cores/snes9x_libretro_android.so\"}]}",
        )
        write("saves/Quest (USA).srm", under = ra)
        raSync()
        assertTrue(GameKey(raPkg, game.path) in records.read().noCore)
        assertEquals(emptyList(), requests)
    }

    private val flat = withCores + "sort_savefiles_enable = \"false\"\nsort_savestates_enable = \"false\"\n"
    private val choices = listOf(CoreChoice("gpsp", "gpSP"), CoreChoice("mgba", "mGBA"))

    private fun twoCores() {
        installCore("mgba", "mGBA")
        installCore("gpsp", "gpSP")
    }

    @Test
    fun thePlayerIsAskedWhichOfTwoCoresTheyUse() {
        val key = GameKey(raPkg, retroArchGame(history = false, config = flat).path)
        twoCores()
        write("saves/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(mapOf(key to choices), records.read().openCoreQuestions)
        settings.update { it.withCore(key, "gpsp", null) }
        records.update { it.withoutCoreQuestion(key, emptySet()) }
        assertEquals(emptyMap(), records.read().coreQuestions)
        raSync()
        assertEquals("gpsp", requests.single().layout)
        assertEquals(emptyMap(), records.read().coreQuestions)
    }

    @Test
    fun anAnswerForTheSystemCountsUntilALogNamesAnotherCore() {
        val key = GameKey(raPkg, retroArchGame(history = false, config = flat).path)
        twoCores()
        write("saves/Quest (USA).srm", under = ra)
        settings.update { it.withCore(key, "gpsp", "gba") }
        raSync()
        assertEquals("gpsp", requests.single().layout)
        write("playlists/logs/mGBA/Quest (USA).lrtl", under = ra)
        write("saves/Quest (USA).srm", "a longer save", under = ra)
        raSync()
        assertEquals("mgba", requests.last().layout)
    }

    @Test
    fun aGameOnlyInRommIsAskedAboutWithoutWaiting() {
        val key = GameKey(raPkg, retroArchGame(history = false, config = withCores).path)
        twoCores()
        roms = mutableListOf(rom(9, "AGBQUEST", platform = "gba").copy(name = "Quest"))
        remoteSaves = listOf(version(9, "mgba"))
        raSync()
        assertEquals(mapOf(key to choices), records.read().coreQuestions)
        // Back up only leaves it in RomM, so nothing waits for the answer.
        assertEquals(emptyMap(), records.read().openCoreQuestions)
    }

    /** RetroArch doesn't read a save outside its core folders. */
    @Test
    fun aSaveOutsideTheCoreFoldersSaysSo() {
        val key = GameKey(raPkg, retroArchGame(history = false, config = withCores).path)
        twoCores()
        write("saves/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(mapOf(key to LeftOut.NO_CORE_FOLDER), records.read().leftOut)
        assertEquals(emptyMap(), records.read().coreQuestions)
        write("saves/mGBA/Quest (USA).srm", under = ra)
        File(ra, "saves/mGBA/Quest (USA).srm").setLastModified(1_000)
        raSync()
        assertEquals("mgba", requests.single().layout)
    }

    /** Nothing tells whose save it is, so an answer would not either. */
    @Test
    fun aCoreThatAlsoPlaysANamesakeIsNotOffered() {
        retroArchGame(history = false, config = flat)
        twoCores()
        File(games, "Quest (USA).gb").writeText("another game")
        identities["Quest (USA).gb"] = GameIdentity("gb", "DMGQUEST", "DMGQUEST", "DMGQUEST", 0)
        write("saves/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(emptyMap(), records.read().coreQuestions)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aCoreHasTheNameThatRetroArchListsItUnder() {
        val info = "corename = \"ParaLLEl N64\"\ndisplay_name = \"Nintendo - Nintendo 64 (ParaLLEl)\"\n"
        assertEquals("ParaLLEl", InstalledCore.of("parallel_n64", info)?.label)
        val plain = "corename = \"Flycast\"\ndisplay_name = \"Sega Dreamcast\"\n"
        assertEquals("Sega Dreamcast", InstalledCore.of("flycast", plain)?.label)
    }

    /** RetroArch was played in it since the player answered. */
    @Test
    fun aPlayTimeLogCountsBeforeTheAnswer() {
        val game = retroArchGame(history = false, config = flat)
        twoCores()
        write("saves/Quest (USA).srm", under = ra)
        settings.update { it.withCore(GameKey(raPkg, game.path), "gpsp", null) }
        write("playlists/logs/mGBA/Quest (USA).lrtl", under = ra)
        raSync()
        assertEquals("mgba", requests.single().layout)
    }

    /** The history knows the core, so an answer could be the wrong one. */
    @Test
    fun nothingIsAskedWhileTheHistoryCantBeRead() {
        val key = GameKey(raPkg, retroArchGame(history = false, config = flat).path)
        twoCores()
        File(raData, "content_history.lpl").writeText("{cut")
        write("saves/Quest (USA).srm", under = ra)
        raSync()
        settings.update { it.withCore(key, "gpsp", "gba") }
        raSync()
        assertEquals(mapOf(key to LeftOut.HISTORY_UNREADABLE), records.read().leftOut)
        assertEquals(emptyMap(), records.read().coreQuestions)
        assertEquals(emptyList(), requests)
    }

    /** The Game Boy game's save in mGBA has the same name, so the answer for the system can't be meant for it. */
    @Test
    fun anAnswerForTheSystemLeavesOutACoreThatPlaysANamesake() {
        val key = GameKey(raPkg, retroArchGame(history = false, config = withCores).path)
        installCore("mgba", "mGBA")
        installCore("gpsp", "gpSP", "Nintendo - Game Boy Advance")
        File(games, "Quest (USA).gb").writeText("another game")
        identities["Quest (USA).gb"] = GameIdentity("gb", "DMGQUEST", "DMGQUEST", "DMGQUEST", 0)
        roms = mutableListOf(rom(9, "AGBQUEST", platform = "gba").copy(name = "Quest"))
        remoteSaves = listOf(version(9, "mgba"))
        settings.update { it.withCore(key, "mgba", "gba") }
        raSync()
        assertEquals(mapOf(key to listOf(choices.first())), records.read().coreQuestions)
    }

    @Test
    fun aForgottenAnswerIsAskedForAgain() {
        val game = LocalGame("/g", 1, 1, "gba", null, null)
        val key = GameKey("ra", "/g")
        val both = Settings().withCore(key, "mgba", "gba").withCore(key, "gpsp", null)
        assertTrue(both.coreAnswers.isFor(game))
        val asked = both.withoutCore(game)
        assertFalse(asked.coreAnswers.isFor(game))
        // The answer still counts for the system's other games.
        assertTrue(asked.coreAnswers.isFor(game.copy(path = "/other")))
        assertTrue(asked.withCore(key, "mgba", "gba").coreAnswers.isFor(game))
    }

    /** The save in Snes9x's folder is of the Super Nintendo game, and this one was never played. */
    @Test
    fun theSaveOfAnotherSystemDoesntTakeTheGameOffItsPlaylistsCore() {
        val game = retroArchGame(history = false, config = withCores)
        twoCores()
        installCore("snes9x", "Snes9x", "Nintendo - Super Nintendo Entertainment System")
        playlist(game, "mgba")
        write("saves/Snes9x/Quest (USA).srm", under = ra)
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        roms[0] = roms[0].copy(name = "Quest")
        remoteSaves = listOf(version(9, "mgba"))
        sync(listOf(dolphin, retroarch), forPackage = raPkg, twoWay = twoWay())
        assertEquals(listOf("mgba"), restored.map { it.collect.layout })
        assertEquals(emptySet(), records.read().noCore)
        // Nor does one of a core that is gone.
        File(cores, "snes9x_libretro_android.so").delete()
        raSync()
        assertEquals(emptyMap(), records.read().leftOut)
    }

    @Test
    fun savesOfSystemsThatDontSyncAreToldApart() {
        val game = retroArchGame(config = withCores)
        installCore("mgba", "mGBA")
        installCore("snes9x", "Snes9x", "Nintendo - Super Nintendo Entertainment System")
        write("saves/mGBA/Other (Europe).srm", under = ra)
        write("saves/Snes9x/Mario.srm", under = ra)
        // Its game file was deleted after it synced.
        write("saves/mGBA/Gone.srm", under = ra)
        val old = File(game.parentFile, "Gone.gba").path
        records.update { it.withGame(old, 7, raPkg) { record -> record.copy(contentHash = "h") } }
        raSync()
        assertEquals(mapOf(raPkg to listOf("Other (Europe)")), records.read().savesWithoutGame)
        assertEquals(mapOf(raPkg to listOf("Mario")), records.read().savesOfOtherSystems)
    }

    /** In one folder for all cores, the history tells which core the save is of. */
    @Test
    fun theHistoryTellsTheSystemOfASaveInAFlatFolder() {
        val game = retroArchGame(config = withCores + "sort_savefiles_enable = \"false\"\n")
        installCore("mgba", "mGBA")
        installCore("snes9x", "Snes9x", "Nintendo - Super Nintendo Entertainment System")
        File(raData, "content_history.lpl").writeText(
            "{\"items\":[{\"path\":\"${game.path}\",\"core_path\":\"/cores/mgba_libretro_android.so\"}," +
                "{\"path\":\"/snes/Mario.sfc\",\"core_path\":\"/cores/snes9x_libretro_android.so\"}]}",
        )
        write("saves/Mario.srm", under = ra)
        write("saves/Other.srm", under = ra)
        raSync()
        assertEquals(mapOf(raPkg to listOf("Other")), records.read().savesWithoutGame)
        assertEquals(mapOf(raPkg to listOf("Mario")), records.read().savesOfOtherSystems)
    }
}
