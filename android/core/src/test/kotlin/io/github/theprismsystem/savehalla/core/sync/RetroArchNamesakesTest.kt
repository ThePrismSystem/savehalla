package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.definitions.FileSaves
import io.github.theprismsystem.savehalla.core.definitions.SavePlace
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.retroarch.Placed
import io.github.theprismsystem.savehalla.core.retroarch.Placement
import io.github.theprismsystem.savehalla.core.retroarch.SharedNames
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Two games whose files have one name, both in RetroArch's history, so they can have one save file between them. */
class RetroArchNamesakesTest : RetroArchSyncFixture() {
    private fun history(vararg played: Pair<File, String>) =
        File(raData, "content_history.lpl").writeText(
            played.joinToString(",", "{\"items\":[", "]}") { (game, core) ->
                "{\"path\":\"${game.path}\",\"core_path\":\"/cores/${core}_libretro_android.so\"}"
            },
        )

    /** Two Game Boy Advance games in two folders, both played in mGBA with RetroArch's own folders per core. */
    private fun oneCore() {
        val quest = retroArchGame()
        val other = File(games, "other/Quest (USA).gba").apply { parentFile.mkdirs() }.apply { writeText("other game") }
        // The identifier goes by name, so the two are told apart by RomM's hashes.
        identities[quest.name] = GameIdentity("gba", "", "", "", 0)
        roms =
            mutableListOf(
                rom(9, null, "gba", setOf(hash(quest))),
                rom(8, null, "gba", setOf(hash(other))),
            )
        history(quest to "mgba", other to "mgba")
        write("saves/mGBA/Quest (USA).srm", "the other game's", ra)
    }

    /** A Nintendo 64 and a Game Boy Advance game, with saves not sorted into folders. */
    private fun twoSystems() {
        val quest = retroArchGame(config = raConfig + "sort_savefiles_enable = \"false\"\n")
        val n64 = File(games, "Quest (USA).n64").apply { writeText("n64 game") }
        identities[n64.name] = GameIdentity("n64", "NQUE", "NQUE", "NQUE", 0)
        roms += rom(8, "NQUE", platform = "n64")
        File(raData, "info/mupen64plus_next_libretro.info").writeText("corename = \"Mupen64Plus-Next\"\n")
        history(quest to "mgba", n64 to "mupen64plus_next")
        write("saves/Quest (USA).srm", "the other game's", ra)
    }

    private fun hash(file: File) = FileHasher.hash(file).sha1

    @Test
    fun oneSaveInACoresFolderIsNotUploadedToTwoGames() {
        oneCore()
        raSync()
        assertEquals(emptyList(), saves)
        assertEquals(
            setOf(LeftOut.SHARED_NAME),
            records
                .read()
                .leftOut.values
                .toSet(),
        )
        assertEquals(2, records.read().leftOut.size)
    }

    @Test
    fun oneSaveInAFlatFolderIsNotUploadedToTwoGames() {
        twoSystems()
        raSync()
        assertEquals(emptyList(), saves)
        assertEquals(
            setOf(LeftOut.SHARED_NAME),
            records
                .read()
                .leftOut.values
                .toSet(),
        )
        assertEquals(2, records.read().leftOut.size)
    }

    @Test
    fun aNewerSaveOfOneIsNotWrittenOverTheFileOfBoth() {
        oneCore()
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        remoteSaves = listOf(version(9, "mgba", hash = "newer"), version(8, "mgba", hash = "content").copy(id = 71))
        sync(listOf(dolphin, retroarch), forPackage = raPkg, twoWay = twoWay())
        assertEquals(emptyList(), restored)
        assertEquals("the other game's", File(ra, "saves/mGBA/Quest (USA).srm").readText())
    }

    @Test
    fun theLaunchCheckLeavesThemOutToo() {
        oneCore()
        raSync()
        val seen = runBlocking { glanceSync(listOf(dolphin, retroarch)).glance(raPkg, access).seen }
        assertEquals(emptyList(), seen.flatMap { it.targets })
    }

    @Test
    fun aSaveOnlyInRommIsToldOfWhenItWouldComeDown() {
        oneCore()
        File(ra, "saves/mGBA/Quest (USA).srm").delete()
        roms[0] = roms[0].copy(name = "Quest")
        remoteSaves = listOf(version(9, "mgba"))
        raSync()
        assertEquals(emptyMap(), records.read().leftOut)
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        sync(listOf(dolphin, retroarch), forPackage = raPkg, twoWay = twoWay())
        assertEquals(
            setOf(LeftOut.SHARED_NAME),
            records
                .read()
                .leftOut.values
                .toSet(),
        )
    }

    /** Two copies of one game have one save, and it is the right one for both. */
    @Test
    fun twoFilesOfOneRommGameShareTheirSave() {
        val quest = retroArchGame()
        val copy = File(games, "copy/Quest (USA).gba").apply { parentFile.mkdirs() }.apply { writeText("rom") }
        history(quest to "mgba", copy to "mgba")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(setOf(9), saves.map { it.romId }.toSet())
        assertEquals(emptyMap(), records.read().leftOut)
    }

    @Test
    fun gamesInTheFoldersOfTwoCoresHaveSavesOfTheirOwn() {
        val quest = retroArchGame()
        val n64 = File(games, "Quest (USA).n64").apply { writeText("n64 game") }
        identities[n64.name] = GameIdentity("n64", "NQUE", "NQUE", "NQUE", 0)
        roms += rom(8, "NQUE", platform = "n64")
        File(raData, "info/mupen64plus_next_libretro.info").writeText("corename = \"Mupen64Plus-Next\"\n")
        history(quest to "mgba", n64 to "mupen64plus_next")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        write("saves/Mupen64Plus-Next/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(setOf(8, 9), saves.map { it.romId }.toSet())
    }

    /** The history has a game that SaveHalla doesn't know, and its file is there. */
    @Test
    fun aGameOutsideTheLibraryCanOwnTheSave() {
        val quest = retroArchGame(config = raConfig + "sort_savefiles_enable = \"false\"\n")
        val snes = File(dir, "elsewhere/Quest (USA).sfc").apply { parentFile.mkdirs() }
        File(raData, "info/snes9x_libretro.info").writeText("corename = \"Snes9x\"\n")
        history(quest to "mgba", snes to "snes9x")
        write("saves/Quest (USA).srm", under = ra)
        raSync()
        // The history still names a file that is gone.
        assertEquals(listOf(9), saves.map { it.romId })
        snes.writeText("snes game")
        saves.clear()
        write("saves/Quest (USA).srm", "a longer save", under = ra)
        raSync()
        assertEquals(emptyList(), saves)
    }

    /** Flycast names saves after the game's ID, and its states after the file. */
    @Test
    fun statesOfGamesWithOneFileNameDontSync() {
        retroArchGame()
        val discs = listOf("crazy", "sonic").map { File(games, "$it/disc.cdi") }
        discs.forEachIndexed { i, disc ->
            disc.apply { parentFile.mkdirs() }.writeText("disc $i")
            roms += rom(20 + i, null, "dc", setOf(hash(disc)))
        }
        identities["disc.cdi"] = GameIdentity("dreamcast", "", "", "", 0)
        File(raData, "info/flycast_libretro.info").writeText("corename = \"Flycast\"\n")
        history(discs[0] to "flycast", discs[1] to "flycast")
        val systems = retroarch.copy(platforms = listOf("dreamcast"), extensions = mapOf("dreamcast" to listOf("cdi")))
        write("system/dc/vmu_save_A1.bin", under = ra)
        val run = { sync(listOf(dolphin, systems), forPackage = raPkg) as SyncResult.Ran }
        assertNull(run().fallback)
        write("states/Flycast/disc.state1", under = ra)
        write("system/dc/vmu_save_A1.bin", "played on", under = ra)
        saves.clear()
        assertContains(checkNotNull(run().fallback), "in the same files: disc.")
        assertEquals(emptyList(), states)
        assertEquals(setOf(20, 21), saves.map { it.romId }.toSet())
    }

    @Test
    fun anAppThatKeepsAllSavesInOneFolderHasTheSameQuestion() {
        val melon =
            retroarch.copy(
                perCore = false,
                fileSaves = FileSaves(appFolder = "${ra.path}/saves", place = SavePlace.APP),
            )
        oneCore()
        File(ra, "saves/mGBA").deleteRecursively()
        write("saves/Quest (USA).srm", under = ra)
        sync(listOf(dolphin, melon), forPackage = raPkg)
        assertEquals(emptyList(), saves)
        assertEquals(
            setOf(LeftOut.SHARED_NAME),
            records
                .read()
                .leftOut.values
                .toSet(),
        )
    }

    private fun playStation(vararg played: File): () -> SyncResult {
        retroArchGame()
        File(raData, "info/pcsx_rearmed_libretro.info").writeText("corename = \"PCSX-ReARMed\"\n")
        history(*played.map { it to "pcsx_rearmed" }.toTypedArray())
        write("saves/PCSX-ReARMed/Crash.srm", under = ra)
        val systems =
            retroarch.copy(
                platforms = listOf("psx"),
                extensions = mapOf("psx" to listOf("cue", "m3u", "chd", "img")),
            )
        return { sync(listOf(dolphin, systems), forPackage = raPkg) }
    }

    private fun psx(
        name: String,
        text: String,
    ) = File(games, name).also {
        it.writeText(text)
        identities[name] = GameIdentity("psx", "SCUS-94900", "SCUS-94900", "SCUS-94900", 0)
    }

    /** Android's shared storage finds the track anyway. */
    @Test
    fun aSheetThatNamesItsTrackInOtherLettersIsOneGameWithIt() {
        roms += rom(30, "SCUS-94900", platform = "psx")
        val track = File(games, "Crash.bin").apply { writeText("track") }
        val cue = psx("Crash.cue", "FILE \"CRASH.BIN\" BINARY\n")
        playStation(track, cue)()
        assertEquals(listOf(30), saves.map { it.romId })
    }

    /** RetroArch's scan of a folder lists the tracks of a disc too. */
    @Test
    fun theFilesOfADiscAreNoOtherGame() {
        roms += rom(30, "SCUS-94900", platform = "psx")
        val track = File(games, "Crash.bin").apply { writeText("track") }
        val cue = psx("Crash.cue", "FILE \"Crash.bin\" BINARY\n")
        playStation(track, cue)()
        assertEquals(listOf(30), saves.map { it.romId })
        assertEquals(emptyMap(), records.read().leftOut)
    }

    @Test
    fun aDiscSheetThatIsListedForItsImageIsNoOtherGame() {
        roms += rom(30, "SCUS-94900", platform = "psx")
        val image = psx("Crash.img", "disc")
        val sheet = File(games, "Crash.ccd").apply { writeText("[CloneCD]") }
        playStation(image, sheet)()
        assertEquals(listOf(30), saves.map { it.romId })
    }

    /** Nothing tells which tracks it has, so the file beside it proves no other game. */
    @Test
    fun aDiscSheetThatCantBeReadProvesNoOtherGame() {
        roms += rom(30, "SCUS-94900", platform = "psx")
        val track = File(games, "Crash.bin").apply { writeText("track") }
        val cue = psx("Crash.cue", "FILE \"Crash.bin\" BINARY\n")
        val run = playStation(track, cue)
        run()
        saves.clear()
        write("saves/PCSX-ReARMed/Crash.srm", "played on", under = ra)
        unreadable += cue.name
        cue.setReadable(false)
        run()
        assertEquals(listOf(30), saves.map { it.romId })
    }

    @Test
    fun aFileBesideASheetThatDoesntNameItIsAnotherGame() {
        roms += rom(30, "SCUS-94900", platform = "psx")
        val other = File(games, "other/Crash.bin").apply { parentFile.mkdirs() }.apply { writeText("another game") }
        val cue = psx("Crash.cue", "FILE \"Crash (Track 1).bin\" BINARY\n")
        playStation(other, cue)()
        assertEquals(emptyList(), saves)
    }

    /** `/sdcard` is a link to the shared storage. */
    @Test
    fun oneFileUnderTwoNamesIsOneGame() {
        val placed = { path: String ->
            val place = Placement("mgba", "/saves/mGBA", "/states/mGBA", emptyMap())
            Placed(path, path, place)
        }
        val two = listOf("/storage/emulated/0/gba/Quest.gba", "/sdcard/gba/Quest.gba").map(placed)
        assertEquals(emptyList(), SharedNames(two).saves)
        assertEquals(emptySet(), SharedNames(two).states)
        assertEquals(1, SharedNames(two + placed("/storage/1234/Quest.gba")).saves.size)
    }

    private var cut = ""

    /** The listing of the folder [cut] stops before its first file. */
    override val access: SaveRootAccess
        get() {
            val whole = super.access
            return object : SaveRootAccess by whole {
                override suspend fun walk(
                    root: String,
                    maxDepth: Int,
                ) = if (root == cut) Walked(emptyList(), truncated = true) else whole.walk(root, maxDepth)
            }
        }

    /** Without its playlist, nothing tells that the other game has the save too. */
    @Test
    fun aGameThatSharedItsSaveWaitsWhileThePlaylistsCantBeRead() {
        twoSystems()
        val (quest, n64) = listOf("Quest (USA).gba", "Quest (USA).n64").map { File(games, it) }
        history(quest to "mgba")
        val item = "{\"path\":\"${n64.path}\",\"core_path\":\"/cores/mupen64plus_next_libretro_android.so\"}"
        write("playlists/N64.lpl", "{\"items\":[$item]}", ra)
        raSync()
        assertEquals(2, records.read().leftOut.size)
        cut = "${ra.path}/playlists"
        raSync()
        assertEquals(emptyList(), saves)
        assertEquals(LeftOut.SHARED_NAME, records.read().leftOut[GameKey(raPkg, quest.path)])
        cut = ""
        File(ra, "playlists/N64.lpl").delete()
        raSync()
        assertEquals(listOf(9), saves.map { it.romId })
        assertEquals(emptyMap(), records.read().leftOut)
    }

    /** The file is half restored, so the other game with that name must not send it either. */
    @Test
    fun aSharedSaveThatWaitsToGoBackIsSentForNeitherGame() {
        twoSystems()
        val quest = File(games, "Quest (USA).gba").path
        val n64 = File(games, "Quest (USA).n64")
        val kept =
            runBlocking {
                safetyIn(
                    File(dir, "kept"),
                ) { now }.open(quest, ra.path, listOf("saves/Quest (USA).srm")) { from, into ->
                    File(from).copyTo(into, overwrite = true)
                }
            }
        records.update { it.copy(pendingPutBacks = mapOf(GameKey(raPkg, quest) to kept.folder.path)) }
        raSync()
        assertEquals(emptyList(), saves)
        assertEquals(
            setOf(LeftOut.SHARED_NAME),
            records
                .read()
                .leftOut.values
                .toSet(),
        )
        // The wait ends by itself once the copy is back, and with the other file renamed the game syncs.
        sync(listOf(dolphin, retroarch), forPackage = raPkg, twoWay = twoWay())
        assertEquals(emptyMap(), records.read().pendingPutBacks)
        assertEquals(emptyList(), saves)
        n64.delete()
        now += DAY
        raSync()
        assertEquals(listOf(9), saves.map { it.romId })
    }
}
