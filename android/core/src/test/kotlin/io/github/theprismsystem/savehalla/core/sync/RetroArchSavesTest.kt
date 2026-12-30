package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Where RetroArch's cores keep saves, with the definition as it ships. */
class RetroArchSavesTest : ShippedSyncFixture() {
    private val ra = "com.retroarch.aarch64"
    private val home = "$SHARED/Android/data/$ra/files"
    private val appData = "/data/data/$ra"

    private fun play(
        file: String,
        identity: GameIdentity,
        core: String,
        inside: String = "",
        config: String = "",
    ) {
        val (id, name) = core.split(':')
        game(file, identity, if (identity.platform == "dreamcast") "dc" else identity.platform)
        put("$home/retroarch.cfg", config)
        put("$appData/info/${id}_libretro.info", "corename = \"$name\"\n")
        val path = "${games.path}/$file$inside"
        put(
            "$appData/content_history.lpl",
            "{\"items\":[{\"path\":\"$path\",\"core_path\":\"/cores/${id}_libretro_android.so\"}]}",
        )
    }

    private fun collected(): CollectRequest = collected(ra)

    @Test
    fun mupen64PlusNextSavesUnderItsOwnName() {
        play("a.z64", n64, "mupen64plus_next_gles3:mupen64plus_next_gles3")
        put("$home/saves/Mupen64Plus-Next/a.srm")
        assertEquals("$home/saves/Mupen64Plus-Next", collected().saveRoot)
    }

    @Test
    fun flycastsCardIsInTheSystemFolder() {
        play("a.gdi", dreamcast, "flycast:Flycast", config = "system_directory = \"$SHARED/bios\"\n")
        put("$SHARED/bios/dc/vmu_save_A1.bin")
        put("$SHARED/bios/dc/dc_boot.bin")
        val request = collected()
        assertEquals("$SHARED/bios/dc", request.saveRoot)
        assertEquals("flycast", request.layout)
    }

    @Test
    fun flycastWithAVmuPerGameUsesTheSaveFolder() {
        play("a.gdi", dreamcast, "flycast:Flycast")
        put("$home/config/Flycast/Flycast.opt", "reicast_per_content_vmus = \"VMU A1\"\nreicast_region = \"USA\"\n")
        put("$home/saves/Flycast/T-8116D__50.A1.bin")
        val request = collected()
        assertEquals("$home/saves/Flycast", request.saveRoot)
        assertEquals(mapOf("reicast_per_content_vmus" to "VMU A1"), request.options)
    }

    @Test
    fun systemFilesBesideTheGameHoldFlycastsCard() {
        play("a.gdi", dreamcast, "flycast:Flycast", config = "systemfiles_in_content_dir = \"true\"\n")
        put("${games.path}/dc/vmu_save_A1.bin")
        assertEquals("${games.path}/dc", collected().saveRoot)
    }

    @Test
    fun aGamesOwnCoreOptionsWinOverItsFoldersAndTheCores() {
        play("a.pbp", psx, "swanstation:SwanStation")
        val config = "$home/config/SwanStation"
        val option = "swanstation_MemoryCards_Card1Type"
        put("$home/saves/SwanStation/SLUS-00594_1.mcd")
        put("$home/retroarch-core-options.cfg", "$option = \"PerGame\"\n")
        assertEquals("PerGame", collected().options[option])
        listOf("SwanStation" to "Shared", "games" to "Libretro", "a" to "PerGameTitle").forEach { (name, value) ->
            put("$config/$name.opt", "$option = \"$value\"\n")
            put("$home/saves/SwanStation/SLUS-00594_1.mcd", "changed for $value")
            assertEquals(value, collected().options[option])
        }
        put("$home/retroarch.cfg", "game_specific_options = \"false\"\nglobal_core_options = \"true\"\n")
        put("$home/saves/SwanStation/SLUS-00594_1.mcd", "changed once more")
        assertEquals("PerGame", collected().options[option])
    }

    @Test
    fun aCardGamesShareIsFoundByTheIdsOnIt() {
        play("a.pbp", psx, "pcsx_rearmed:PCSX-ReARMed")
        put("$home/saves/PCSX-ReARMed/pcsx-card2.mcd")
        cardOwner = "SLUS-99999"
        run(ra)
        assertEquals(emptyList(), requests)
        cardOwner = psx.titleId
        assertTrue("pcsx-card2.mcd" in collected().listing)
    }

    @Test
    fun segaCdsBackupRamIsShared() {
        play("a.chd", GameIdentity("segacd", "T-93175", "T-93175", "T-93175", 0), "genesis_plus_gx:Genesis Plus GX")
        put("$home/saves/Genesis Plus GX/scd_U.brm")
        assertEquals(listOf("scd_U.brm"), collected().listing)
    }

    @Test
    fun savesInAFolderOfTheCoresOwnAreFound() {
        val saturn = GameIdentity("saturn", "MK-81088", "MK-81088", "MK-81088", 0)
        play("a.chd", saturn, "kronos:Kronos")
        put("$home/saves/Kronos/kronos/saturn/b.ram")
        run(ra)
        assertEquals(emptyList(), requests)
        put("$home/saves/Kronos/kronos/saturn/a.ram")
        collected()
    }

    @Test
    fun pspSavesAreFoundInTheCoresFolder() {
        play("a.cso", GameIdentity("psp", "ULUS10041", "ULUS10041", "ULUS-10041", 0), "ppsspp:PPSSPP")
        put("$home/saves/PPSSPP/PSP/SAVEDATA/ULUS10041DATA/A")
        assertEquals("ppsspp", collected().layout)
    }

    @Test
    fun anOlderBeetleSaturnSaveIsReadWhereItIs() {
        play("a.chd", GameIdentity("saturn", "MK-81088", "MK-81088", "MK-81088", 0), "mednafen_saturn:Beetle Saturn")
        val saves = "$home/saves/Beetle Saturn"
        put("$saves/a.bkr")
        assertEquals("mednafen", collected().options["beetle_saturn_save_method"])
        put("$saves/a.srm")
        assertEquals(emptyMap(), collected().options)
        File(at("$saves/a.srm")).delete()
        File(at("$saves/a.bkr")).delete()
        put("$saves/a.bcr")
        assertEquals(emptyMap(), collected().options)
    }

    @Test
    fun defaultFoldersAreOnSharedStorageOnceItHasThem() {
        play("a.z64", n64, "parallel_n64:ParaLLEl N64")
        put("$SHARED/RetroArch/saves/ParaLLEl N64/a.srm")
        assertEquals("$SHARED/RetroArch/saves/ParaLLEl N64", collected().saveRoot)
    }

    @Test
    fun turningRetroArchOffLeavesTheOtherCoresAlone() {
        play("a.pbp", psx, "swanstation:SwanStation")
        play("a.z64", n64, "parallel_n64:ParaLLEl N64")
        roms[1] = rom(21, n64.titleId, "n64")
        put(
            "$appData/content_history.lpl",
            """{"items":[
            {"path":"${games.path}/a.pbp","core_path":"/cores/swanstation_libretro_android.so"},
            {"path":"${games.path}/a.z64","core_path":"/cores/parallel_n64_libretro_android.so"}]}""",
        )
        put("$home/saves/SwanStation/SLUS-00594_1.mcd")
        put("$home/saves/ParaLLEl N64/a.srm")
        whileCollecting = { settings.update { it.copy(watched = emptySet()) } }
        run(ra)
        assertEquals(1, requests.size)
        whileCollecting = {}
        run(ra)
        assertTrue("$home/saves/ParaLLEl N64" in requests.map { it.saveRoot.removePrefix(device.path) })
    }

    @Test
    fun overridesThatAreOffAreLeftAlone() {
        play("a.z64", n64, "parallel_n64:ParaLLEl N64", config = "auto_overrides_enable = \"false\"\n")
        put("$home/config/ParaLLEl N64/ParaLLEl N64.cfg", "savefile_directory = \"$SHARED/elsewhere\"\n")
        put("$home/saves/ParaLLEl N64/a.srm")
        assertEquals("$home/saves/ParaLLEl N64", collected().saveRoot)
    }

    private fun zip(name: String) =
        ZipOutputStream(File(games, name).outputStream()).use { zip ->
            listOf("readme.txt", "disc/Inner.z64").forEach {
                zip.putNextEntry(ZipEntry(it))
                zip.write(it.toByteArray())
            }
        }

    @Test
    fun aZippedGameIsSyncedByTheNameRetroArchGivesIt() {
        play("Outer.zip", n64, "parallel_n64:ParaLLEl N64", inside = "#disc/Inner.z64")
        zip("Outer.zip")
        // By its name the zip matches nothing: only the hash of the game in it does.
        roms.clear()
        roms += rom(20, null, "n64", setOf(sha1("disc/Inner.z64")))
        put("$home/saves/ParaLLEl N64/Inner.srm")
        assertEquals("${games.path}/Inner.z64", collected().contentPath)
        // Opened as the zip itself, it's named after that.
        play("Outer.zip", n64, "parallel_n64:ParaLLEl N64")
        zip("Outer.zip")
        roms.removeAt(roms.lastIndex)
        put("$home/saves/ParaLLEl N64/Outer.srm")
        assertEquals("${games.path}/Outer.zip", collected().contentPath)
    }

    private fun sha1(text: String) =
        io.github.theprismsystem.savehalla.core.library.FileHasher
            .hash(File(dir, "hash").apply { writeText(text) })
            .sha1

    private companion object {
        val n64 = GameIdentity("n64", "NZLE", "NZLE", "NZLE", 0)
        val psx = GameIdentity("psx", "SLUS-00594", "SLUS-00594", "SLUS_005.94", 0)
        val dreamcast = GameIdentity("dreamcast", "T-8116D  50", "T-8116D  50", "T-8116D  50", 0)
    }

    private val tree = "content://com.android.externalstorage.documents/tree/1234-ABCD%3Aemu"
    private val saf = "saf://content:%2F%2Fcom.android.externalstorage.documents%2Ftree%2F1234-ABCD%253Aemu"

    @Test
    fun aFolderRetroArchMayNotOpenIsPassedOverForItsOwn() {
        val gba = GameIdentity("gba", "AGB-X", "AGB-X", "AGB-X", 0)
        val config = "savefile_directory = \"$saf/saves\"\nsavestate_directory = \"$saf/states\"\n"
        play("a.gba", gba, "mgba:mGBA", config = config)
        put("/storage/1234-ABCD/emu/saves/mGBA/a.srm", "old")
        put("/storage/1234-ABCD/emu/states/keep")
        put("$home/saves/mGBA/a.srm", "newer")
        grants = FolderGrants(setOf(tree), allFiles = false)
        assertEquals("/storage/1234-ABCD/emu/saves/mGBA", collected().saveRoot)
        grants = FolderGrants(emptySet(), allFiles = true)
        requests.clear()
        val ran = assertIs<SyncResult.Ran>(run(ra))
        assertEquals("$home/saves/mGBA", requests.single().saveRoot.removePrefix(device.path))
        assertEquals(
            "RetroArch can't open /storage/1234-ABCD/emu/saves, so it saves in $home/saves. " +
                "Choose the folder again in RetroArch's settings, under Directory. " +
                "RetroArch can't open /storage/1234-ABCD/emu/states, so it saves in $home/states. " +
                "Choose the folder again in RetroArch's settings, under Directory.",
            ran.fallback,
        )
    }

    @Test
    fun aSaveFolderThatIsGoneIsPassedOverToo() {
        play(
            "a.gba",
            GameIdentity("gba", "AGB-X", "AGB-X", "AGB-X", 0),
            "mgba:mGBA",
            config = "savefile_directory = \"$SHARED/gone/saves\"\n",
        )
        put("$home/saves/mGBA/a.srm")
        assertEquals("$home/saves/mGBA", collected().saveRoot)
    }

    private val gba = GameIdentity("gba", "AGB-X", "AGB-X", "AGB-X", 0)

    @Test
    fun aCardThatIsOutLeavesTheOtherFoldersAlone() {
        play("a.gba", gba, "mgba:mGBA", config = "savefile_directory = \"/storage/9999-9999/saves\"\n")
        put("$home/saves/mGBA/a.srm", "an old one")
        val ran = assertIs<SyncResult.Ran>(run(ra))
        assertEquals(emptyList(), requests)
        assertEquals(
            "RetroArch keeps saves or states on the SD card /storage/9999-9999, which isn't in. They sync again " +
                "when it is.",
            ran.fallback,
        )
    }

    @Test
    fun aCardThatIsOutHoldsBackOnlyWhatIsOnIt() {
        play("a.gba", gba, "mgba:mGBA", config = "savestate_directory = \"/storage/9999-9999/states\"\n")
        put("$home/saves/mGBA/a.srm")
        put("$home/states/mGBA/a.state", "an old one")
        val ran = assertIs<SyncResult.Ran>(run(ra))
        assertEquals(1, requests.size)
        assertEquals(emptyList(), states)
        assertTrue("9999-9999" in ran.fallback.orEmpty())
    }

    @Test
    fun anOverridesMissingFolderLeavesTheOneFromTheSettings() {
        play("a.gba", gba, "mgba:mGBA", config = "savefile_directory = \"$SHARED/mine\"\n")
        put("$home/config/mGBA/mGBA.cfg", "savefile_directory = \"$SHARED/gone\"\n")
        put("$SHARED/mine/mGBA/a.srm")
        put("$home/saves/mGBA/a.srm", "an old one")
        assertEquals("$SHARED/mine/mGBA", collected().saveRoot)
    }

    /** A state in the folder RetroArch falls back to can be years old, and RomM keeps only one copy. */
    private fun syncThenLoseTheFolder(oldState: Long) {
        play("a.gba", gba, "mgba:mGBA", config = "savestate_directory = \"$SHARED/mine\"\n")
        put("$SHARED/mine/mGBA/a.state", "newest")
        run(ra)
        assertEquals(1, states.size)
        File(at("$SHARED/mine")).deleteRecursively()
        put("$home/states/mGBA/a.state", "the other one")
        File(at("$home/states/mGBA/a.state")).setLastModified(oldState)
        states.clear()
        run(ra)
    }

    @Test
    fun anOldStateElsewhereIsNotBackedUp() {
        syncThenLoseTheFolder(oldState = 1_000_000L)
        assertEquals(emptyList(), states)
    }

    @Test
    fun aNewStateElsewhereIsBackedUp() {
        syncThenLoseTheFolder(oldState = System.currentTimeMillis() + 60_000)
        assertEquals(1, states.size)
    }
}
