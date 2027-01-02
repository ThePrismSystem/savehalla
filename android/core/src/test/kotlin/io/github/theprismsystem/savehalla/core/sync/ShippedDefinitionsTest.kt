package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.foldersOf
import io.github.theprismsystem.savehalla.core.definitions.sharingAnyFolder
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.N64Rom
import io.github.theprismsystem.savehalla.core.library.n64Rom
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Every definition as it ships, synced over the folders its emulator would leave on a device. */
class ShippedDefinitionsTest : ShippedSyncFixture() {
    /** Package, its save root, the save below it, a game file, and the game. */
    private class Plain(
        val pkg: String,
        val root: String,
        val save: String,
        val file: String,
        val identity: GameIdentity,
        val installed: String? = null,
    )

    private val plain =
        listOf(
            Plain("org.dolphinemu.dolphinemu", "files", "GC/USA/Card A/01-GSHE-A.gci", "a.gcm", gshe),
            Plain("dev.eden.eden_emulator", "files", "$EDEN/$USER/$SWITCH/s", "a.xci", switch),
            Plain("org.citron.citron_emu", "files", "$EDEN/$USER/$SWITCH/s", "a.xci", switch),
            Plain("dev.lemon.lemon_emulator", "files", "$EDEN/$USER/$SWITCH/s", "a.nsz", switch),
            Plain("org.ppsspp.ppsspp", "files", "PSP/SAVEDATA/ULUS10041DATA/A", "a.cso", psp),
            Plain("org.ppsspp.ppssppduo", "files", "PSP/SAVEDATA/ULUS10041DATA/A", "a.cso", psp),
            Plain("com.github.stenzek.duckstation", "files", "memcards/A_1.mcd", "a.chd", psx),
            Plain("com.nanodata.armsx", "files", "psxlab/cards/card1.mcd", "a.chd", psx),
            Plain("xyz.aethersx2.android", "files", "memcards/Mcd001.ps2", "a.chd", ps2),
            Plain("com.armsx2", "files", "memcards/Mcd001.ps2", "a.chd", ps2),
            Plain("com.sbro.emucorex", "files", "memcards/Mcd001.ps2", "a.chd", ps2),
            Plain("info.cemu.cemu", "files", "mlc01/usr/save/00050000/101C9500/user/80000001/s", "a.wua", wiiu),
            Plain("dev.dfd.fractal", "files", "mlc01/usr/save/00050000/101C9500/user/80000001/s", "a.wua", wiiu),
            Plain("org.citra.emu", "files/citra-emu", "$CONSOLE/title/00040000/00033500/data/s", "a.3ds", n3ds),
            Plain("dev.nxnative.android.thormesh", "files", "saves/$SWITCH/s", "a.nsp", switch),
            Plain("xendroid.compose", "files/compose", "content/E/4D5307E6/00000001/s", "a.iso", xbox360),
            Plain("dev.nxnative.android.peanuts", "files", "saves/$SWITCH/s", "a.xci", switch),
            Plain("dev.asterwake.android", "files", "saves/$SWITCH/s", "a.nsp", switch),
            Plain("dev.bananative.android", "files", "saves/$SWITCH/s", "a.nsp", switch),
            Plain(
                "org.vita3k.emulator",
                "files/vita",
                "ux0/user/00/savedata/PCSE00120/s",
                "param.sfo",
                GameIdentity("psvita", "PCSE00120", "PCSE00120", "PCSE00120", 0),
                installed = "ux0/app/PCSE00120/sce_sys/param.sfo",
            ),
            Plain(
                "aenu.aps3e",
                "files/aps3e/config",
                "dev_hdd0/home/00000001/savedata/BLUS30443-A/s",
                "PARAM.SFO",
                ps3,
                installed = "dev_hdd0/game/BLUS30443/PS3_GAME/PARAM.SFO",
            ),
            Plain(
                "com.armsx3",
                "files/config",
                "dev_hdd0/home/00000001/savedata/BLUS30443-A/s",
                "PARAM.SFO",
                ps3,
                installed = "dev_hdd0/game/BLUS30443/PS3_GAME/PARAM.SFO",
            ),
            Plain(
                "net.rpcsx",
                "files/config",
                "dev_hdd0/home/00000001/savedata/BLUS30443-A/s",
                "PARAM.SFO",
                ps3,
                installed = "dev_hdd0/game/BLUS30443/PS3_GAME/PARAM.SFO",
            ),
        )

    @Test
    fun everyDefinitionSyncsAtItsDefaults() {
        plain.forEach { case ->
            games.listFiles().orEmpty().forEach { it.delete() }
            stores.times.update { RefreshTimes() }
            library.update { LibraryIndex(emptyList()) }
            identities.clear()
            roms.clear()
            val root = "$SHARED/Android/data/${case.pkg}/${case.root}"
            if (case.installed == null) {
                game(case.file, case.identity, case.identity.platform.replace("gamecube", "ngc"))
            } else {
                put("$root/${case.installed}")
                identities[case.file] = case.identity
                roms += rom(20, case.identity.titleId, case.identity.platform.replace("gamecube", "ngc"))
            }
            put("$root/${case.save}")
            cardOwner = case.identity.titleId
            val request = collected(case.pkg)
            assertEquals(root, request.saveRoot, case.pkg)
            assertTrue(case.save in request.listing, "${case.pkg}: ${request.listing}")
            assertEquals(definitions.single { case.pkg in it.packages }.layout, request.layout)
        }
        val covered = plain.map { it.pkg } + OTHER_TESTS
        assertEquals(emptyList(), definitions.filter { d -> d.packages.none { it in covered } }.map { it.id })
    }

    @Test
    fun cemuAndFractalReadTheirMovedSaves() {
        listOf("info.cemu.cemu", "dev.dfd.fractal").forEach { app ->
            game("a.wua", wiiu)
            put("${data(app)}/settings.xml", "<content><mlc_path>$SHARED/Wii U</mlc_path></content>")
            put("$SHARED/Wii U/usr/save/00050000/101C9500/user/80000001/s")
            val request = collected(app)
            assertEquals("$SHARED/Wii U", request.redirects["mlc01"], app)
            assertTrue("mlc01/usr/save/00050000/101C9500/user/80000001/s" in request.listing, app)
            stores.records.update { SyncRecords() }
        }
    }

    @Test
    fun seedlessDsSyncsBesideTheGameAndFromItsOwnStorage() {
        val pkg = "com.seedlessds.app"
        val own = "/data/data/$pkg/files"
        game("Kart.nds", GameIdentity("nds", "AMCE", "AMCE", "AMCE", 0))
        put("$own/SeedlessDS/user/backup/Kart.dsv")
        val inApp = collected(pkg)
        assertEquals("$own/SeedlessDS/user/backup", inApp.saveRoot)
        assertEquals("desmume", inApp.layout)
        put("${games.path}/Kart.dsv")
        assertEquals(games.path, collected(pkg).saveRoot)
    }

    @Test
    fun gopher64SavesGoByTheGamesNameAndHash() {
        val pkg = "io.github.gopher64.gopher64"
        game("Mario (USA).z64", GameIdentity("n64", "NSME", "NSME", "NSME", 0))
        game("Zelda (USA).z64", GameIdentity("n64", "NZLE", "NZLE", "NZLE", 0), id = 21)
        File(games, "Mario (USA).z64").writeBytes(n64Rom("SUPER MARIO 64"))
        File(games, "Zelda (USA).z64").writeBytes(n64Rom("ZELDA"))
        val rom = checkNotNull(N64Rom.read(File(games, "Mario (USA).z64")))
        put("${data(pkg)}/data/saves/${rom.saveName}.eep")
        put("${data(pkg)}/data/states/${rom.saveName}.state3")
        val request = collected(pkg)
        assertEquals("${data(pkg)}/data/saves", request.saveRoot)
        assertEquals(listOf("SUPER MARIO 64-${rom.hash.take(8)}.eep"), request.listing)
        assertEquals(rom, request.n64)
        assertEquals("NSME", request.game.titleId)
        assertEquals(listOf(20), states.map { it.romId })
        assertEquals(
            setOf(rom, N64Rom.read(File(games, "Zelda (USA).z64"))),
            library
                .read()
                .games
                .map { it.n64 }
                .toSet(),
        )
    }

    @Test
    fun aGopher64SaveFromRommGetsTheNameOnTheDevice() {
        val pkg = "io.github.gopher64.gopher64"
        game("Mario (USA).z64", GameIdentity("n64", "NSME", "NSME", "NSME", 0))
        File(games, "Mario (USA).z64").writeBytes(n64Rom("SUPER MARIO 64"))
        val rom = checkNotNull(N64Rom.read(File(games, "Mario (USA).z64")))
        settings.update { it.copy(mode = SyncMode.TWO_WAY, watched = setOf(pkg)) }
        File(at("${data(pkg)}/data/saves")).mkdirs()
        remoteSaves =
            listOf(
                RommSave(
                    5,
                    "eeprom",
                    Settings.SHARED_SLOT,
                    "2026-12-23T10:00:00",
                    "theirs",
                    20,
                    "mupen64plus_standalone",
                    "dev-2",
                ),
            )
        val result = sync(definitions, forPackage = pkg, twoWay = twoWay())
        assertEquals(1, assertIs<SyncResult.Ran>(result).pulled, "$result")
        assertEquals(rom, restored.single().collect.n64)
        val record =
            records
                .read()
                .games.values
                .single()
        assertEquals(setOf("saves/${rom.saveName}.eep"), record.snapshot.keys)
    }

    @Test
    fun flycastGamesAreFoundByTheirMemoryCards() {
        val pkg = "com.flycast.emulator"
        game("Sonic.gdi", GameIdentity("dreamcast", "MK-51000", "MK-51000", "MK-51000", 0), "dc")
        game("Crazy Taxi.chd", GameIdentity("dreamcast", "T40509D 50", "T40509D 50", "T40509D 50", 0), "dc", id = 21)
        game("Old Name.cdi", GameIdentity("dreamcast", "T-8116D", "T-8116D", "T-8116D", 0), "dc", id = 22)
        game("No Save.gdi", GameIdentity("dreamcast", "HDR-0001", "HDR-0001", "HDR-0001", 0), "dc", id = 23)
        put("${data(pkg)}/data/dc_nvmem.bin")
        put("${data(pkg)}/data/MK-51000_vmu_save_A1.bin")
        put("${data(pkg)}/data/T40509D_50_vmu_save_A1.bin")
        put("${data(pkg)}/data/Old Name.cdi_vmu_save_A1.bin")
        run(pkg)
        assertEquals(setOf("MK-51000", "T40509D 50", "T-8116D"), requests.map { it.game.titleId }.toSet())
    }

    @Test
    fun aFlycastCardForAllGamesIsAskedForEach() {
        val pkg = "com.flycast.emulator"
        game("Sonic.gdi", GameIdentity("dreamcast", "MK-51000", "MK-51000", "MK-51000", 0), "dc")
        game("Crazy Taxi.chd", GameIdentity("dreamcast", "T40509D", "T40509D", "T40509D", 0), "dc", id = 21)
        put("${data(pkg)}/emu.cfg", "[config]\nPerGameVmu = no\n")
        put("${data(pkg)}/data/vmu_save_A1.bin")
        run(pkg)
        assertEquals(setOf("MK-51000", "T40509D"), requests.map { it.game.titleId }.toSet())
    }

    @Test
    fun aFlycastGamesOwnSettingSaysWhichCardItHas() {
        val pkg = "com.flycast.emulator"
        game("Sonic.gdi", GameIdentity("dreamcast", "MK-51000", "MK-51000", "MK-51000", 0), "dc")
        game("Crazy Taxi.chd", GameIdentity("dreamcast", "T40509D", "T40509D", "T40509D", 0), "dc", id = 21)
        put("${data(pkg)}/emu.cfg", "[config]\nPerGameVmu = yes\n\n[MK-51000]\nconfig.PerGameVmu = no\n")
        put("${data(pkg)}/data/MK-51000_vmu_save_A1.bin")
        put("${data(pkg)}/data/T40509D_vmu_save_A1.bin")
        run(pkg)
        assertEquals(
            mapOf("MK-51000" to "no", "T40509D" to "yes"),
            requests.associate { it.game.titleId to it.options["PerGameVmu"] },
        )
    }

    @Test
    fun flycastReadsEachFileFromTheFolderThatHasIt() {
        val pkg = "com.flycast.emulator"
        val home = "$SHARED/Flycast"
        val card = "MK-51000_vmu_save_A1.bin"
        game("Sonic.gdi", GameIdentity("dreamcast", "MK-51000", "MK-51000", "MK-51000", 0), "dc")
        prefs(pkg, text("home_directory", home))
        put("$home/data/$card")
        put("$home/data/Sonic_2.state")
        put(
            "$home/emu.cfg",
            "[config]\nDreamcast.VMUPath = $SHARED/VMU\n" +
                "Dreamcast.SavestatePath = $SHARED/One;$SHARED/Two/\nPerGameVmu = no\n",
        )
        val before = collected(pkg)
        assertEquals("$home/data", before.saveRoot)
        assertEquals(emptyMap(), before.redirects)
        assertEquals("no", before.options["PerGameVmu"])
        put("$SHARED/VMU/$card")
        put("$SHARED/VMU/notes.txt")
        put("$SHARED/One/Sonic_2.state")
        put("$SHARED/Two/Sonic_2.state")
        put("$SHARED/Two/Sonic.state")
        stores.records.update { SyncRecords() }
        assertEquals(
            mapOf(
                card to "$SHARED/VMU/$card",
                "Sonic_2.state" to "$SHARED/One/Sonic_2.state",
                "Sonic.state" to "$SHARED/Two/Sonic.state",
            ),
            collected(pkg).redirects,
        )
    }

    @Test
    fun twoEmulatorsWithOneMemoryCardFolderDontWorkAtOnce() {
        newFoldersStop = true
        val cards = "$SHARED/PS2/memcards"
        val builds = listOf("xyz.aethersx2.android", "com.armsx2")
        game("Ico.iso", ps2)
        put("$cards/Mcd001.ps2")
        prefs(builds[0], text("Folders/MemoryCards", cards))
        put("${data(builds[0])}/memcards/old.ps2")
        assertEquals(SyncResult.Skipped(SkipReason.NEW_FOLDERS), run(builds[0]))
        assertEquals(setOf(data(builds[0]), cards), records.read().foldersOf(builds[0]))
        assertIs<SyncResult.Ran>(run(builds[0]))
        records.update { it.copy(groupFolders = it.groupFolders + (builds[1] to setOf(data(builds[1]), cards))) }
        val sharing = definitions.sharingAnyFolder(builds[0], builds.toSet(), records.read())
        assertEquals(builds.toSet(), sharing)
    }

    @Test
    fun edensNewEmptySaveFolderIsUsed() {
        val pkg = "dev.eden.eden_emulator"
        game("a.xci", switch)
        put("${data(pkg)}/nand/user/save/0000000000000000/$USER/$SWITCH/old")
        put("${data(pkg)}/config/config.ini", "[UI]\nPaths\\save_directory=$SHARED/Eden\n")
        put("$SHARED/Eden/readme")
        run(pkg)
        assertEquals(emptyList(), requests)
        put("$SHARED/Eden/user/save/0000000000000000/$USER/$SWITCH/new")
        assertEquals("$SHARED/Eden/user/save", collected(pkg).redirects["nand/user/save"])
    }

    @Test
    fun aNewerFlycastStateInRommIsNotReplaced() {
        val pkg = "com.flycast.emulator"
        game("Sonic.gdi", GameIdentity("dreamcast", "MK-51000", "MK-51000", "MK-51000", 0), "dc")
        put("${data(pkg)}/data/MK-51000_vmu_save_A1.bin")
        put("${data(pkg)}/data/Sonic.state", "old")
        settings.update { it.copy(watched = setOf(pkg), mode = SyncMode.TWO_WAY) }
        val sync = { sync(definitions, forPackage = pkg, twoWay = twoWay()) }
        sync()
        assertEquals(listOf("Sonic.state"), states.map { it.fileName })
        assertEquals(
            setOf("Sonic.state"),
            records
                .read()
                .games.values
                .single()
                .states.keys,
        )
        val sent = states.single()
        remoteStates = listOf(RommState(1, sent.fileName, "now", sent.romId, md5("old"), sent.emulator, "dev-1"))
        sync()
        assertEquals(1, states.size)
        // Another device has played on since.
        remoteStates = remoteStates.map { it.copy(id = 2, contentHash = md5("state 2"), originDeviceId = "dev-2") }
        sync()
        assertEquals(1, states.size)
        assertEquals("state 2", File(at("${data(pkg)}/data/Sonic.state")).readText())
    }

    @Test
    fun aFlycastGameWithOnlyAStateIsFound() {
        val pkg = "com.flycast.emulator"
        game("Sonic.gdi", GameIdentity("dreamcast", "MK-51000", "MK-51000", "MK-51000", 0), "dc")
        put("${data(pkg)}/data/dc_nvmem.bin")
        put("${data(pkg)}/data/Sonic_2.state")
        run(pkg)
        assertEquals(listOf("Sonic_2.state"), states.map { it.fileName })
    }

    private fun md5(text: String) = FileHasher.hash(File(dir, "hashed").apply { writeText(text) }).md5

    @Test
    fun citronReadsItsOwnSaveFolderAndNotThatOfEden() {
        game("a.xci", switch)
        val config = "${data("org.citron.citron_emu")}/config/config.ini"
        val eden = "[UI]\nPaths\\save_directory=$SHARED/Eden\nPaths\\nand_directory=$SHARED/Eden\n"
        put(
            config,
            "$eden[Data%20Storage]\nglobal_custom_save_path_enabled=true\nglobal_custom_save_path=$SHARED/C/nand",
        )
        put("$SHARED/Eden/user/save/0000000000000000/$USER/$SWITCH/old")
        put("$SHARED/C/nand/user/save/0000000000000000/$USER/$SWITCH/s")
        // Citron Neo moves only the saves, and its users stay in the folder that the app makes.
        val users = "nand/system/save/8000000000000010/su/avators/profiles.dat"
        put("${data("org.citron.citron_emu")}/$users")
        val request = collected("org.citron.citron_emu")
        assertEquals(mapOf("nand/user/save" to "$SHARED/C/nand/user/save"), request.redirects)
        assertTrue(users in request.listing, "${request.listing}")
        assertTrue("$EDEN/$USER/$SWITCH/s" in request.listing, "${request.listing}")
        assertTrue(request.listing.none { it.endsWith("old") })
    }

    @Test
    fun rpcsxSyncsTheUserInUse() {
        val root = "${data("net.rpcsx")}/config"
        put("$root/dev_hdd0/game/BLUS30443/PS3_GAME/PARAM.SFO")
        identities["PARAM.SFO"] = ps3
        roms += rom(20, ps3.titleId, "ps3")
        prefs("net.rpcsx", text("active_user", "00000002"), "app_prefs")
        listOf("00000001", "00000002").forEach { put("$root/dev_hdd0/home/$it/savedata/BLUS30443-A/s") }
        assertEquals("00000002", collected("net.rpcsx").profile)
    }

    @Test
    fun turnipReadsItsOwnPreferences() {
        game("a.chd", ps2)
        prefs("xyz.aethersx2.android", text("Folders/MemoryCards", "$SHARED/Other"))
        prefs("xyz.aethersx2.tturnip", text("Folders/MemoryCards", "$SHARED/Cards"))
        put("$SHARED/Cards/Mcd001.ps2")
        put("${data("xyz.aethersx2.tturnip")}/sstates/x")
        cardOwner = ps2.titleId
        assertEquals("$SHARED/Cards", collected("xyz.aethersx2.tturnip").redirects["memcards"])
    }

    @Test
    fun x360MobileReadsItsPrivateFolderAndAMovedContentFolder() {
        game("a.iso", xbox360)
        val root = "/data/data/emu.x360mobile.com/files"
        put("$root/content/E/4D5307E6/00000001/s")
        val first = collected("emu.x360mobile.com")
        assertEquals(root to "xenia_edge", first.saveRoot to first.layout)
        put("$root/xenia-edge.config.toml", "[Storage]\ncontent_root = \"$SHARED/X360\"\n")
        put("$SHARED/X360/E/4D5307E6/00000001/s", "newer")
        stores.records.update { SyncRecords() }
        assertEquals("$SHARED/X360", collected("emu.x360mobile.com").redirects["content"])
    }

    @Test
    fun fractalUsesTheDataFolderThePlayerChose() {
        game("a.wua", wiiu)
        prefs("dev.dfd.fractal", text("path", "$SHARED/Fractal"), "data_folder")
        put("$SHARED/Fractal/mlc01/usr/save/00050000/101C9500/user/80000001/s")
        assertEquals("$SHARED/Fractal", collected("dev.dfd.fractal").saveRoot)
    }

    @Test
    fun fractalUsesItsOwnFolderWithoutAccessToAllFiles() {
        game("a.wua", wiiu)
        prefs("dev.dfd.fractal", text("path", "$SHARED/Fractal"), "data_folder")
        put("$SHARED/Fractal/mlc01/usr/save/00050000/101C9500/user/80000001/s")
        put("${data("dev.dfd.fractal")}/mlc01/usr/save/00050000/101C9500/user/80000001/s")
        grants = FolderGrants(emptySet(), allFiles = false)
        assertEquals(data("dev.dfd.fractal"), collected("dev.dfd.fractal").saveRoot)
    }

    @Test
    fun threeCompsSaveIsSentWhereAzaharHasIt() {
        val id = "0004000000033500"
        game("a.3ds", GameIdentity("3ds", id, "00040000/00033500", id, 0))
        put("/data/data/io.github.exaltds/files/savedata/$id/user/savedata/$id/main")
        put("/data/data/io.github.exaltds/files/savedata/$id/user/savedata/$id.format")
        val zeros = "0".repeat(32)
        val data = "sdmc/Nintendo 3DS/$zeros/$zeros/title/00040000/00033500/data"
        val files = collected("io.github.exaltds").listing.filterNot { it.endsWith("/") }
        assertEquals(setOf("$data/00000001/main", "$data/00000001.metadata"), files.toSet())
    }

    @Test
    fun azaharAndLime3dsNameTheirFolder() {
        val azahar = "org.azahar_emu.azahar"
        val lime = "io.github.lime3ds.android"
        game("a.3ds", GameIdentity("3ds", "0004000000033500", "00040000/00033500", "0004000000033500", 0))
        val tree = "content://com.android.externalstorage.documents/tree/primary%3A"
        prefs(azahar, text("CITRA_DIRECTORY", "${tree}Azahar"))
        prefs(lime, text("LIME3DS_DIRECTORY", "${tree}Lime"))
        listOf("Azahar", "Lime").forEach { put("$SHARED/$it/sdmc/Nintendo 3DS/0/0/title/00040000/00033500/data/s") }
        assertEquals("$SHARED/Azahar", collected(azahar).saveRoot)
        assertEquals("$SHARED/Lime", collected(lime).saveRoot)
    }

    @Test
    fun hakuxReadsItsDriveFolders() {
        val pkg = "com.rfandango.haku_x"
        game("a.xiso", GameIdentity("xbox", "4D530004", "4d530004", "4D530004", 0))
        put("/data/data/$pkg/files/native/hdd/Partition1/UDATA/4d530004/s")
        assertEquals("/data/data/$pkg/files/native/hdd/Partition1", collected(pkg).saveRoot)
    }

    @Test
    fun dolphinCsUsesTheFolderOfItsMode() {
        val pkg = "com.joeyos.dolphinemu"
        val card = "/storage/1234-ABCD"
        game("a.gcm", gshe, "ngc")
        listOf(data(pkg), "$SHARED/dolphin-emu", "$card/dolphin-emu").forEach { put("$it/$gci") }
        val used =
            listOf(0, 1, 2).map { mode ->
                prefs(pkg, "<int name=\"userDirectoryMode\" value=\"$mode\" />")
                sdCards = listOf(card)
                stores.records.update { it.copy(saveRoots = emptyMap(), games = emptyMap()) }
                collected(pkg).saveRoot
            }
        assertEquals(listOf(data(pkg), "$SHARED/dolphin-emu", "$card/dolphin-emu"), used)
        grants = FolderGrants(emptySet(), allFiles = false)
        prefs(pkg, "<int name=\"userDirectoryMode\" value=\"1\" />")
        stores.records.update { it.copy(saveRoots = emptyMap(), games = emptyMap()) }
        assertEquals(data(pkg), collected(pkg).saveRoot)
        grants = null
        prefs(pkg, "<int name=\"userDirectoryMode\" value=\"2\" />")
        sdCards = emptyList()
        assertTrue("SD card" in assertFailsWith<IOException> { run(pkg) }.message.orEmpty())
    }

    @Test
    fun dolphinReadsTheCardSizeItShipsForAGame() {
        val pkg = "org.dolphinemu.dolphinemu"
        game("a.gcm", gshe, "ngc")
        val root = data(pkg)
        put("$root/$gci")
        val shipped = "/data/data/$pkg/files/Sys/GameSettings"
        put("$shipped/GSH.ini", "[Core]\nMemoryCardSize = 2\n")
        put("$shipped/GAL.ini", "[Core]\nMemoryCardSize = 0\n")
        assertEquals("2", collected(pkg).options["MemoryCardSize"])
        // The player's own setting for the game wins.
        put("$root/GameSettings/GSHE01.ini", "[Core]\nmemorycardsize = \"4\"\n")
        put("$root/$gci", "changed")
        assertEquals("4", collected(pkg).options["MemoryCardSize"])
        File(at("$shipped/GSH.ini")).delete()
        File(at("$root/GameSettings/GSHE01.ini")).delete()
        put("$root/$gci", "changed again")
        assertEquals("-1", collected(pkg).options["MemoryCardSize"])
    }

    @Test
    fun aWiiGamesOwnNandFolderIsRead() {
        val pkg = "org.dolphinemu.dolphinemu"
        game("a.wbfs", GameIdentity("wii", "0001000053554B45", "00010000/53554b45", "SUKE", 0))
        val root = data(pkg)
        put("$root/Wii/title/00010000/53554b45/data/s", "old")
        put("$SHARED/Nand/title/00010000/53554b45/data/s")
        put("$root/GameSettings/SUKE01.ini", "[Main.General]\nNANDRootPath = $SHARED/Nand/\n")
        val request = collected(pkg)
        assertEquals("$SHARED/Nand/title/00010000/53554b45", request.redirects["Wii/title/00010000/53554b45"])
        put("$root/GameSettings/SUKE01.ini", "[Main.General]\nNANDRootPath = /storage/9999-0000/Nand\n")
        assertTrue("SD card" in assertFailsWith<IOException> { run(pkg) }.message.orEmpty())
    }

    @Test
    fun aWiiDiscInACisoFileIsAWiiGame() {
        val pkg = "org.dolphinemu.dolphinemu"
        game("a.ciso", GameIdentity("wii", "53554B45", "00010000/53554b45", "SUKE", 0))
        put("${data(pkg)}/Wii/title/00010000/53554b45/data/s")
        assertEquals("${data(pkg)}", collected(pkg).saveRoot)
    }

    @Test
    fun aCardInDolphinsSlotBIsNamed() {
        val pkg = "org.dolphinemu.dolphinemu"
        game("a.gcm", gshe, "ngc")
        put("${data(pkg)}/$gci")
        assertEquals(null, (run(pkg) as SyncResult.Ran).fallback)
        put("${data(pkg)}/GC/USA/Card B/01-GSHE-B.gci")
        assertTrue("slot B" in (run(pkg) as SyncResult.Ran).fallback.orEmpty())
    }

    @Test
    fun ppssppUsesAFolderNamedPspAsItIs() {
        val pkg = "org.ppsspp.ppsspp"
        game("a.cso", psp)
        put("/data/data/$pkg/files/memstick_dir.txt", "$SHARED/roms/psp\n")
        put("$SHARED/roms/PSP/SAVEDATA/ULUS10041DATA/A")
        File(at("$SHARED/roms/psp")).mkdirs()
        assertEquals("$SHARED/roms", collected(pkg).saveRoot)
    }

    @Test
    fun ppssppOnSharedStorageIsFoundPastItsEmptyFolder() {
        val pkg = "org.ppsspp.ppsspp"
        game("a.cso", psp)
        put("${data(pkg)}/log.txt")
        put("$SHARED/PSP/SAVEDATA/ULUS10041DATA/A")
        assertEquals(SHARED, collected(pkg).saveRoot)
    }

    @Test
    fun edensNewerFoldersWin() {
        val pkg = "dev.eden.eden_emulator"
        game("a.xci", switch)
        val saves = "${data(pkg)}/nand/user/save"
        val user = "01f4cb1e1e6e290011b1deeb" + "ba2d5d12"
        put("$saves/account/$user/$SWITCH/0/s")
        put("$saves/device/$SWITCH/0/s")
        val request = collected(pkg)
        assertEquals(
            mapOf(
                "$EDEN/$USER/$SWITCH" to "$saves/account/$user/$SWITCH/0",
                "$EDEN/${"0".repeat(32)}/$SWITCH" to "$saves/device/$SWITCH/0",
            ),
            request.redirects,
        )
        assertTrue("$EDEN/$USER/$SWITCH/s" in request.listing)
    }

    @Test
    fun edenKeepsItsOwnFolderWhileThePickedOneIsGone() {
        val pkg = "dev.eden.eden_emulator"
        game("a.xci", switch)
        put("${data(pkg)}/config/config.ini", "[UI]\nPaths\\save_directory=$SHARED/Gone\n")
        put("${data(pkg)}/$EDEN/$USER/$SWITCH/s")
        assertEquals(emptyMap(), collected(pkg).redirects)
        put("${data(pkg)}/config/config.ini", "[UI]\nPaths\\save_directory=/storage/9999-0000/Eden\n")
        assertFailsWith<IOException> { run(pkg) }
    }

    @Test
    fun peanutsPlaysTheAppsSaveUntilTheFolderHasOne() {
        val pkg = "dev.nxnative.android.peanuts"
        game("a.xci", switch)
        prefs(pkg, text("save_dir", "$SHARED/Saves/"), "peanuts")
        File(at("$SHARED/Saves")).mkdirs()
        put("${data(pkg)}/saves/$SWITCH/s")
        assertEquals("${data(pkg)}/saves/$SWITCH", collected(pkg).redirects["saves/$SWITCH"])
        // It played from the folder once, so it stays there.
        put("${data(pkg)}/saves-folder/$SWITCH", "$SHARED/Saves")
        run(pkg)
        assertEquals(emptyList(), requests)
        File(at("${data(pkg)}/saves-folder/$SWITCH")).delete()
        put("$SHARED/Saves/$SWITCH/s", "newer")
        assertEquals(mapOf("saves" to "$SHARED/Saves"), collected(pkg).redirects)
    }

    @Test
    fun anotherPeanutsUsersSavesAreNamed() {
        val pkg = "dev.nxnative.android.peanuts"
        game("a.xci", switch)
        put("${data(pkg)}/saves/$SWITCH/s")
        put("${data(pkg)}/saves/${SWITCH}_user_${"ab".repeat(16)}/s")
        assertTrue("more than one user" in (run(pkg) as SyncResult.Ran).fallback.orEmpty())
    }

    @Test
    fun aCardArmsx2KeepsForAGameIsUsedAtOnce() {
        val pkg = "com.armsx2"
        game("a.chd", ps2)
        prefs(
            pkg,
            text("config.game.SLUS-20152", "{&quot;memoryCardSlot1Filename&quot;:&quot;Own.ps2&quot;}"),
            "ARMSX2",
        )
        put("${data(pkg)}/memcards/Own.ps2")
        cardOwner = ps2.titleId
        assertEquals("Own.ps2", collected(pkg).options["Slot1_Filename"])
    }

    @Test
    fun peanutsWithItsFolderGoneSaysNothingOfTheAppsSave() {
        val pkg = "dev.nxnative.android.peanuts"
        game("a.xci", switch)
        prefs(pkg, text("save_dir", "$SHARED/Saves"), "peanuts")
        put("${data(pkg)}/saves/$SWITCH/s")
        assertEquals(BackupOutcome.Done(0, 0), (run(pkg) as SyncResult.Ran).outcome)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aMovedEdenNandHoldsTheNewerFoldersToo() {
        val pkg = "dev.eden.eden_emulator"
        game("a.xci", switch)
        put("${data(pkg)}/config/config.ini", "[UI]\nPaths\\nand_directory=$SHARED/Nand\n")
        put("$SHARED/Nand/user/save/device/$SWITCH/0/s")
        val nobody = "$EDEN/${"0".repeat(32)}/$SWITCH"
        assertEquals("$SHARED/Nand/user/save/device/$SWITCH/0", collected(pkg).redirects[nobody])
    }

    @Test
    fun aGameWithoutSettingsOfItsOwnKeepsArmsx2sCard() {
        val pkg = "com.armsx2"
        game("a.chd", ps2)
        prefs(pkg, text("config.game.SLUS-20152", "{&quot;other&quot;:1}"), "ARMSX2")
        put("${data(pkg)}/memcards/Mcd001.ps2")
        cardOwner = ps2.titleId
        assertEquals(null, collected(pkg).options["Slot1_Filename"]?.takeIf { it == "Own.ps2" })
    }

    private companion object {
        const val SWITCH = "0100000000010000"
        const val EDEN = "nand/user/save/0000000000000000"
        const val USER = "125D2DBAEBDEB11100296E1E1ECBF401"

        /** Synced in tests of their own, as their folders come from settings or their games' cores. */
        val OTHER_TESTS =
            listOf(
                "org.azahar_emu.azahar",
                "io.github.exaltds",
                "io.github.pocketnative",
                "com.pokedaisy.app",
                "fr.portnatif.ctrnative",
                "io.github.maddex712.wiids",
                "com.rfandango.haku_x",
                "com.izzy2lost.x1box",
                "emu.x360mobile.com",
                "me.magnum.melondualds",
                "me.magnum.melonds",
                "com.seedlessds.app",
                "com.flycast.emulator",
                "io.github.gopher64.gopher64",
                "com.joeysretro.joey64",
                "com.swordfish.lemuroid",
                "com.retroarch.aarch64",
                "com.virtualapplications.play",
                "io.wip.pico8",
                "org.scummvm.scummvm",
                "dev.vitanative.library",
            )
        val switch = GameIdentity("switch", SWITCH, SWITCH, SWITCH, 0)
        val n3ds = GameIdentity("3ds", "0004000000033500", "00040000/00033500", "0004000000033500", 0)
        val psp = GameIdentity("psp", "ULUS10041", "ULUS10041", "ULUS-10041", 0)
        val psx = GameIdentity("psx", "SLUS-00594", "SLUS-00594", "SLUS_005.94", 0)
        val ps2 = GameIdentity("ps2", "SLUS-20152", "BASLUS-20152", "SLUS_201.52", 0)
        val ps3 = GameIdentity("ps3", "BLUS30443", "BLUS30443", "BLUS30443", 0)
        val wiiu = GameIdentity("wiiu", "00050000101C9500", "00050000/101C9500", "00050000101C9500", 0)
        val xbox360 = GameIdentity("xbox360", "4D5307E6", "4D5307E6", "4D5307E6", 0)
    }
}
