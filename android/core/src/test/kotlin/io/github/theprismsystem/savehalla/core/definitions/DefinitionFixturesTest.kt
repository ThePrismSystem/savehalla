package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DefinitionFixturesTest {
    private fun definition(id: String) = DefinitionLoader.loadAll().single { it.id == id }

    private fun fixture(id: String): File = File(requireNotNull(javaClass.getResource("/fixtures/$id")).toURI())

    private fun readerFor(id: String): (String) -> String? =
        { path ->
            File(fixture(id), path.removePrefix("{root}/")).takeIf { it.isFile }?.readText()
        }

    /** Reads the fixture's copies of files in the emulator's private folder. */
    private fun appReader(id: String): (String) -> String? = { path -> readerFor(id)(path.removePrefix("{app_data}/")) }

    private val luigi = GameIdentity("gamecube", "475A4C45", "GZLE", "GZLE", 0)

    @Test
    fun dolphinStateSlot() {
        assertEquals(3, definition("dolphin").states.single().matches("GZLE01.s03", luigi))
    }

    @Test
    fun dolphinStateOtherGame() {
        assertNull(definition("dolphin").states.single().matches("GALE01.s01", luigi))
    }

    @Test
    fun dolphinFixtureStateMatches() {
        val rule = definition("dolphin").states.single()
        val names = File(fixture("dolphin"), rule.folder).list().orEmpty().sorted()
        assertEquals(listOf(3), names.mapNotNull { rule.matches(it, luigi) })
    }

    @Test
    fun azaharStateSlot() {
        val game = GameIdentity("3ds", "0004000000033500", "00040000/00033500", "0004000000033500", 0)
        assertEquals(2, definition("azahar").states.single().matches("0004000000033500.02.cst", game))
    }

    @Test
    fun azaharMovieStateIsNotASlot() {
        val game = GameIdentity("3ds", "0004000000033500", "00040000/00033500", "0004000000033500", 0)
        val rule = definition("azahar").states.single()
        assertNull(rule.matches("0004000000033500.movie0000000000000001.02.cst", game))
    }

    @Test
    fun duckstationStateSlot() {
        val game = GameIdentity("psx", "SLUS-00594", "SLUS-00594", "SLUS_005.94", 0)
        assertEquals(2, definition("duckstation").states.single().matches("SLUS-00594_2.sav", game))
    }

    @Test
    fun duckstationResumeStateIsNotASlot() {
        val game = GameIdentity("psx", "SLUS-00594", "SLUS-00594", "SLUS_005.94", 0)
        assertNull(definition("duckstation").states.single().matches("SLUS-00594_resume.sav", game))
    }

    @Test
    fun pcsx2StateSlot() {
        val game = GameIdentity("ps2", "SLUS-20152", "BASLUS-20152", "SLUS_201.52", 0)
        val rule = definition("nethersx2").states.single()
        assertEquals(1, rule.matches("SLUS-20152 (1A2B3C4D).01.p2s", game))
        assertNull(rule.matches("SLUS-20152 (1A2B3C4D).01.p2s.backup", game))
    }

    @Test
    fun ppssppStateSlot() {
        val game = GameIdentity("psp", "ULUS10041", "ULUS10041", "ULUS-10041", 0)
        assertEquals(4, definition("ppsspp").states.single().matches("ULUS10041_1.00_4.ppst", game))
    }

    @Test
    fun badHexTitleIdNeverMatches() {
        val broken = GameIdentity("gamecube", "XYZ", "", "", 0)
        assertNull(definition("dolphin").states.single().matches("GZLE01.s03", broken))
    }

    @Test
    fun dolphinOptionsFromFixture() {
        assertEquals(
            mapOf("SlotA" to "1", "MemoryCardSize" to "-1"),
            definition("dolphin").readOptions(readerFor("dolphin")),
        )
    }

    @Test
    fun duckstationDefaultsCardType() {
        val options = definition("duckstation").readOptions(appReader("duckstation"))
        assertEquals(mapOf("Card1Type" to "PerGameTitle"), options)
    }

    @Test
    fun pcsx2OptionsFromFixture() {
        val pkg = "xyz.aethersx2.android"
        val options = definition("nethersx2").readOptions { appReader("nethersx2")(it.replace("{package}", pkg)) }
        assertEquals(mapOf("Slot1_Filename" to "Mcd001.ps2", "Slot2_Filename" to "Mcd002.ps2"), options)
    }

    @Test
    fun azaharRootFromPreferences() {
        val source = definition("azahar").saveRootFrom.first()
        val prefs = File(fixture("azahar"), "shared_prefs/org.azahar_emu.azahar_preferences.xml").readText()
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3AAzahar",
            source.read(prefs),
        )
    }

    @Test
    fun dolphinCsRootFromPreferences() {
        val source = definition("dolphin").saveRootFrom.first()
        val prefs = File(fixture("dolphincs"), "shared_prefs/com.joeyos.dolphinemu_preferences.xml").readText()
        assertEquals("/storage/1234-ABCD/Emulation/dolphin-emu", source.read(prefs))
    }

    @Test
    fun dolphinCsDefaultFolderIgnoresAnOldCustomPath() {
        val source = definition("dolphin").saveRootFrom.first()
        val prefs =
            "<map><string name=\"customUserDirPath\">/storage/1234-ABCD/old</string>" +
                "<int name=\"userDirectoryMode\" value=\"0\" /></map>"
        assertNull(source.read(prefs))
    }

    @Test
    fun dolphinCustomPathWithoutAFolderModeIsNull() {
        val source = definition("dolphin").saveRootFrom.first()
        assertNull(source.read("<map><string name=\"customUserDirPath\">/storage/1234-ABCD/x</string></map>"))
    }

    @Test
    fun armsx1ReadsItsDataFolder() {
        val source = definition("armsx1").saveRootFrom.first()
        val prefs = File(fixture("armsx1"), "shared_prefs/ARMSX2.xml").readText()
        assertEquals("/storage/1234-ABCD/Android/data/com.nanodata.armsx/files", source.rootFrom(prefs))
        // Internal storage removes the setting, which leaves the default folder.
        assertNull(source.rootFrom("<map><string name=\"bios\">/x</string></map>"))
    }

    @Test
    fun armsx2ReadsItsSystemFolder() {
        val source = definition("armsx2").saveRootFrom.first()
        val prefs = File(fixture("armsx2"), "shared_prefs/ARMSX2.xml").readText()
        assertEquals("/storage/1234-ABCD/Android/data/com.armsx2/files", source.rootFrom(prefs))
        // Older versions stored the chosen folder as a document tree link.
        val legacy =
            "<map><string name=\"systemDir\">" +
                "content://com.android.externalstorage.documents/tree/primary%3APCSX2</string></map>"
        assertEquals("${PathTemplate.SHARED}/PCSX2", source.rootFrom(legacy))
        assertEquals(
            mapOf("memcards" to "/storage/1234-ABCD/PS2/cards", "sstates" to "/data/root/mystates"),
            moved("armsx2", "armsx2"),
        )
    }

    @Test
    fun ppssppRootFromText() {
        val source = definition("ppsspp").saveRootFrom.first()
        val text = File(fixture("ppsspp"), "memstick_dir.txt").readText()
        assertEquals("/storage/emulated/0/PSP Games", source.read(text))
    }

    @Test
    fun missingPreferenceKeyIsNull() {
        val source = definition("azahar").saveRootFrom.first()
        assertNull(source.read("<map><string name=\"other\">x</string></map>"))
    }

    @Test
    fun unreadablePreferencesThrow() {
        assertFailsWith<IOException> { definition("azahar").saveRootFrom.first().read("not xml") }
    }

    @Test
    fun emptyTextIsNull() {
        assertNull(definition("ppsspp").saveRootFrom.first().read("  \n"))
    }

    private fun folders(
        id: String,
        file: String,
    ): List<String> {
        val text = File(fixture(id), file).readText()
        return definition(id)
            .gameFolders
            .filter { it.file.substringAfterLast('.') == file.substringAfterLast('.') }
            .flatMap { it.folders(text) }
            .distinct()
    }

    @Test
    fun dolphinReadsItsGameFolders() {
        assertEquals(listOf("/storage/emulated/0/Games/GameCube"), folders("dolphin", "Config/Dolphin.ini"))
    }

    @Test
    fun edenReadsItsGameFolders() {
        assertEquals(
            listOf("/storage/emulated/0/Switch", "/storage/1234-ABCD/Switch"),
            folders("eden", "config/config.ini"),
        )
    }

    @Test
    fun duckstationReadsItsGameFolders() {
        assertEquals(
            listOf("/storage/emulated/0/PSX", "/storage/1234-ABCD/PSX", "/storage/1234-ABCD/More"),
            folders("duckstation", "shared_prefs/com.github.stenzek.duckstation_preferences.xml"),
        )
    }

    @Test
    fun pcsx2ReadsItsGameFolders() {
        assertEquals(
            listOf("/storage/emulated/0/PS2"),
            folders("nethersx2", "shared_prefs/xyz.aethersx2.android_preferences.xml"),
        )
    }

    @Test
    fun armsx2ReadsItsGameFoldersFromItsPreferences() {
        val prefs = File(fixture("armsx2"), "shared_prefs/ARMSX2.xml").readText()
        assertEquals(
            listOf("/storage/emulated/0/PS2", "/storage/1234-ABCD/PS2 Games"),
            definition("armsx2").gameFolders.flatMap { it.folders(prefs) }.distinct(),
        )
        // Versions before the folder list kept one folder under "roms".
        val legacy = "<map><string name=\"roms\">/storage/emulated/0/Old PS2</string></map>"
        assertEquals(
            listOf("/storage/emulated/0/Old PS2"),
            definition("armsx2").gameFolders.flatMap { it.folders(legacy) },
        )
    }

    @Test
    fun armsx2ReadsItsCardNamesFromItsOwnSettingsFile() {
        // Without its preferences, ARMSX2's PCSX2-Android.ini names the cards.
        assertEquals("SLES-50001.ps2", definition("armsx2").readOptions(readerFor("armsx2"))["Slot1_Filename"])
    }

    @Test
    fun armsx2ReadsItsCardNamesFromItsPreferences() {
        // ARMSX2 writes the running game's settings into PCSX2-Android.ini: its preferences hold everyone's.
        val read = { path: String ->
            File(fixture("armsx2"), path.removePrefix("{app_data}/")).takeIf { it.isFile }?.readText()
        }
        val options = definition("armsx2").readOptions(read)
        assertEquals("Armsx2.ps2", options["Slot1_Filename"])
        assertEquals("Mcd002.ps2", options["Slot2_Filename"])
    }

    @Test
    fun emucorexReadsItsDataStoreAndEachGamesCards() {
        val definition = definition("emucorex")
        val read = { path: String ->
            val file = File(fixture("emucorex"), path.substringAfter('/'))
            PreferencesDataStore.decode(path, file.readBytes())
        }
        val options = definition.readOptions(read)
        assertEquals(mapOf("Slot1_Filename" to "Shared.ps2", "Slot2_Filename" to "Mcd002.ps2"), options)
        val root = definition.saveRootFrom.single().let { it.rootFrom(read(it.file)) }
        assertTrue(root.orEmpty().endsWith("long folder name end"), root)
        val folders = definition.gameFolders.flatMap { it.folders(read(it.file)) }
        assertEquals(listOf("/storage/emulated/0/ROMs/ps2", "/storage/1234-5678/ps2"), folders)

        val games = checkNotNull(definition.gamePreferences).let { it.read(read(it.file)) }
        val run = EmulatorRun("com.sbro.emucorex", definition, "/r", emptyList(), options, gamePreferences = games)
        val slot = { id: String -> run.optionsFor(GameIdentity("ps2", id, id, id, 0))["Slot1_Filename"] }
        assertEquals("Ace.ps2", slot("SLUS-20152"))
        assertEquals("Shared.ps2", slot("SLUS-20001"))
        assertFailsWith<IOException> { definition.gamePreferences?.read("{") }
    }

    @Test
    fun anEmptyCardSlotOfEmucorexNeverStandsForACardItDoesNotUse() {
        val definition = definition("emucorex")
        val (one, two) = listOf("Slot1_Filename", "Slot2_Filename")
        val no = "savehalla no card.ps2"
        val game = GameIdentity("ps2", "SLUS-20152", "SLUS-20152", "SLUS-20152", 0)
        val slots = { options: Map<String, String>, own: Map<String, String> ->
            EmulatorRun("com.sbro.emucorex", definition, "/r", emptyList(), options, gamePreferences = own)
                .optionsFor(game)
                .let { it[one] to it[two] }
        }
        assertEquals("My.ps2" to no, slots(mapOf(two to "My.ps2"), emptyMap()))
        assertEquals("My.ps2" to no, slots(mapOf(one to "My.ps2"), emptyMap()))
        assertEquals("A.ps2" to "B.ps2", slots(mapOf(one to "A.ps2", two to "B.ps2"), emptyMap()))
        val noFirst = mapOf(game.titleId to """{"memoryCardSlot1":""}""")
        assertEquals("B.ps2" to no, slots(mapOf(one to "A.ps2", two to "B.ps2"), noFirst))
        assertEquals(no to no, slots(emptyMap(), emptyMap()))
        // EmuCoreX empties the second slot when both have the same card.
        val same = mapOf(game.titleId to """{"memoryCardSlot1":"b.ps2"}""")
        assertEquals("b.ps2" to no, slots(mapOf(one to "A.ps2", two to "B.ps2"), same))
    }

    @Test
    fun armsx2PerGameCardsReplaceOnlyTheDefaultCard() {
        val pcsx2 = definition("armsx2")
        val game = GameIdentity("ps2", "SCUS-97199", "SCUS-97199", "SCUS-97199", 0)
        val slot = { own: Boolean, card: String?, id: GameIdentity ->
            val options = listOfNotNull(card?.let { "Slot1_Filename" to it }).toMap()
            EmulatorRun(
                "com.armsx2",
                pcsx2,
                "/r",
                emptyList(),
                options,
                ownCards = own,
            ).optionsFor(id)["Slot1_Filename"]
        }
        assertEquals("SCUS-97199.ps2", slot(true, "Mcd001.ps2", game))
        assertEquals("SCUS-97199.ps2", slot(true, null, game))
        // A card chosen for every game, or one game, stays, as ARMSX2's withOwnCard keeps it.
        assertEquals("Mine.ps2", slot(true, "Mine.ps2", game))
        assertEquals("mcd001.ps2", slot(false, "mcd001.ps2", game))
        assertEquals("mcd001.ps2", slot(true, "mcd001.ps2", game.copy(titleId = "")))
    }

    @Test
    fun pcsx2GameSettingsMoveItsCard() {
        val pcsx2 = definition("nethersx2")
        val list = "{app_data}/cache/gamelist.cache"
        assertEquals(
            GameSettingsFiles("gamesettings", GameSettingsNaming.SERIAL_CRC, gameList = list),
            pcsx2.gameSettings,
        )
        val files =
            mapOf(
                "SLUS-20152_1A2B3C4D.ini" to "[MemoryCards]\nSlot1_Filename = Mine.ps2\n",
                "SLUS-20153_00000000.ini" to "[MemoryCards]\nSlot1_Filename = Other.ps2\n",
            )
        val game = GameIdentity("ps2", "SLUS-20152", "SLUS-20152", "SLUS-20152", 0)
        assertEquals(mapOf("Slot1_Filename" to "Mine.ps2"), pcsx2.gameOptions(files, game))
        val other = GameIdentity("ps2", "SLUS-20153", "SLUS-20153", "SLUS-20153", 0)
        assertEquals(emptyMap(), pcsx2.gameOptions(mapOf("SLUS-20153_00000000.ini" to "[EmuCore]\nX = 1\n"), other))
    }

    @Test
    fun ppssppReadsItsGameFolder() {
        assertEquals(listOf("/storage/emulated/0/PSP Games"), folders("ppsspp", "PSP/SYSTEM/ppsspp.ini"))
    }

    @Test
    fun azaharReadsItsGameFolder() {
        val file = "shared_prefs/org.azahar_emu.azahar_preferences.xml"
        assertEquals(listOf("/storage/emulated/0/3DS"), folders("azahar", file))
    }

    @Test
    fun azaharRfReadsEveryGameFolderOnce() {
        val file = "shared_prefs/io.github.rfandango.azahar_preferences.xml"
        assertEquals(listOf("/storage/emulated/0/3DS", "/storage/1234-ABCD/3DS/More"), folders("azahar", file))
    }

    @Test
    fun vita3kFindsItsSaveRootAndPrefPath() {
        val vita3k = definition("vita3k")
        assertEquals(listOf("{android_data}/files/vita"), vita3k.saveRoot)
        val config = File(fixture("vita3k"), "config.yml").readText()
        assertEquals("/storage/1234-ABCD/Vita3K", vita3k.saveRootFrom.first().rootFrom(config))
        assertEquals("01", requireNotNull(vita3k.profileFrom).value(config))
    }

    @Test
    fun vita3kListsInstalledApps() {
        val vita3k = definition("vita3k")
        assertEquals(listOf("ux0/app"), vita3k.installedGames)
        assertEquals(listOf("sce_sys/param.sfo"), vita3k.folderGames)
    }

    @Test
    fun aps3eFindsDevHdd0Games() {
        val aps3e = definition("aps3e")
        assertEquals(listOf("{android_data}/files/aps3e/config"), aps3e.saveRoot)
        assertEquals(listOf("dev_hdd0/game"), aps3e.installedGames)
        assertEquals(listOf("PS3_GAME/PARAM.SFO", "PARAM.SFO"), aps3e.folderGames)
    }

    @Test
    fun armsx3UsesItsConfigFolder() {
        val armsx3 = definition("armsx3")
        assertEquals(listOf("com.armsx3", "com.armsx3.play"), armsx3.packages)
        assertEquals(listOf("{android_data}/files/config"), armsx3.saveRoot)
        assertEquals(
            SaveRootSource(
                Setting("{app_data}/shared_prefs/ARMSX2.xml", SettingFormat.PREFS, "systemDir"),
                subfolder = "config",
            ),
            armsx3.saveRootFrom.single(),
        )
        assertEquals("armsx3", armsx3.layout)
    }

    @Test
    fun cemuFindsMlcSaves() {
        val cemu = definition("cemu")
        assertEquals(listOf("info.cemu.cemu"), cemu.packages)
        assertEquals(listOf("{android_data}/files", "{app_data}/files"), cemu.saveRoot)
        assertEquals(listOf("wua", "wux", "wud", "rpx"), cemu.extensions["wiiu"])
    }

    @Test
    fun cemuReadsGamePathsFromSettings() {
        assertEquals(listOf("/storage/emulated/0/WiiU", "/storage/1234-ABCD/WiiU"), folders("cemu", "settings.xml"))
    }

    @Test
    fun xendroidFindsContentSaves() {
        val xendroid = definition("xendroid")
        assertEquals(listOf("xendroid.compose", "xendroid.compose.fork"), xendroid.packages)
        assertEquals(listOf("{android_data}/files/compose"), xendroid.saveRoot)
        assertEquals("xendroid", xendroid.layout)
    }

    @Test
    fun peanutsFindsSavesInItsFilesFolder() {
        val peanuts = definition("peanuts")
        assertEquals(listOf("{android_data}/files", "{app_data}/files"), peanuts.saveRoot)
        assertEquals(listOf("switch"), peanuts.platforms)
    }

    private fun prefs(vararg strings: Pair<String, String>) =
        strings.joinToString("", "<map>", "</map>") { (key, value) -> "<string name=\"$key\">$value</string>" }

    /**
     * The folders [id]'s settings in the fixture [fixture] move. `{android_data}/files` and
     * `{root}` are the fixture, and `/data/root` is the save root for relative paths.
     */
    private fun moved(
        id: String,
        fixture: String,
    ): Map<String, String> =
        runBlocking {
            checkNotNull(definition(id).saveFolders).moved("/data/root") { file ->
                readerFor(fixture)(file.substringAfter("}/").removePrefix("files/"))
            }
        }

    @Test
    fun edenReadsMovedSaveAndNandFolders() {
        // Android's [UI] Paths keys win over [Data Storage]. An empty save folder means the NAND's.
        assertEquals(
            mapOf(
                "nand" to "/storage/1234-ABCD/Eden/nand",
                "nand/user/save" to "/storage/1234-ABCD/Eden Saves!/user/save",
            ),
            moved("eden", "eden-moved"),
        )
        assertEquals(mapOf("nand" to "/storage/1234-ABCD/old/nand"), moved("eden", "eden-nand-only"))
        assertEquals(emptyMap(), moved("eden", "eden"))
    }

    @Test
    fun dolphinReadsTheWiiNandRoot() {
        assertEquals(mapOf("Wii" to "/storage/1234-ABCD/Dolphin/Wii"), moved("dolphin", "dolphin-moved"))
        assertEquals(emptyMap(), moved("dolphin", "dolphin"))
    }

    @Test
    fun dolphinIniMovesCardsAndGciFolders() {
        assertEquals("{root}/Config/Dolphin.ini", definition("dolphin").dolphinCards)
        val ini = checkNotNull(readerFor("dolphin-moved")("Config/Dolphin.ini"))
        // A custom card or GCI folder keeps its name and takes the game's region. GCI folders say
        // JPN for Japan.
        assertEquals(
            mapOf(
                "GC/MemoryCardA.USA.raw" to "/storage/1234-ABCD/Dolphin/Cards/Mine.USA.raw",
                "GC/MemoryCardA.EUR.raw" to "/storage/1234-ABCD/Dolphin/Cards/Mine.EUR.raw",
                "GC/MemoryCardA.JAP.raw" to "/storage/1234-ABCD/Dolphin/Cards/Mine.JAP.raw",
                "GC/USA/Card A" to "/storage/1234-ABCD/Dolphin/GCI/USA",
                "GC/EUR/Card A" to "/storage/1234-ABCD/Dolphin/GCI/EUR",
                "GC/JAP/Card A" to "/storage/1234-ABCD/Dolphin/GCI/JPN",
            ),
            DolphinCards.redirects(ini).filterKeys { !it.contains(Regex("\\d")) },
        )
        // The override is used as it is, for every region.
        val override = "[Core]\nGCIFolderAPath = /sd/GCI\nGCIFolderAPathOverride = /sd/Shared/\n"
        assertEquals(
            listOf("GC/USA/Card A", "GC/EUR/Card A", "GC/JAP/Card A").associateWith { "/sd/Shared" },
            DolphinCards.redirects(override),
        )
        assertEquals(emptyMap(), DolphinCards.redirects("[Core]\nSlotA = 8\n"))
    }

    @Test
    fun dolphinGameSettingsMoveItsCard() {
        val dolphin = definition("dolphin")
        assertEquals(
            GameSettingsFiles(
                "GameSettings",
                GameSettingsNaming.DOLPHIN,
                shipped = "{app_data}/files/Sys/GameSettings",
            ),
            dolphin.gameSettings,
        )
        val files =
            File(fixture("dolphin-moved"), "GameSettings").listFiles().orEmpty().associate { it.name to it.readText() }
        // GZL.ini, then GZLE01.ini: Dolphin's own order, the later winning. Revision 1's file isn't this disc's.
        assertEquals(mapOf("SlotA" to "1"), dolphin.gameOptions(files, luigi))
        val other = GameIdentity("gamecube", "47534845", "GSHE", "GSHE", 0)
        assertEquals(emptyMap(), dolphin.gameOptions(files, other))
    }

    @Test
    fun duckStationGameSettingsMoveItsCards() {
        val duckstation = definition("duckstation")
        // Relative folders are below the data folder. A relative card path is below the card
        // folder.
        assertEquals(
            mapOf(
                "memcards" to "/storage/1234-ABCD/PSX/cards",
                "savestates" to "/data/root/mystates",
                "gamesettings" to "/storage/1234-ABCD/PSX/gamesettings",
                "memcards/shared_card_2.mcd" to "/storage/1234-ABCD/PSX/cards/mine.mcd",
            ),
            moved("duckstation", "duckstation-moved"),
        )
        assertEquals(
            "gamesettings" to GameSettingsNaming.SERIAL,
            duckstation.gameSettings?.let { it.folder to it.naming },
        )
        val files =
            File(fixture("duckstation-moved"), "gamesettings").listFiles().orEmpty().associate {
                it.name to
                    it.readText()
            }
        val ff7 = GameIdentity("psx", "SCUS-94163", "SCUS-94163", "SCUS-94163", 0)
        assertEquals(mapOf("Card1Type" to "Shared"), duckstation.gameOptions(files, ff7))
    }

    @Test
    fun duckStationGameSettingsNameItsOwnSharedCard() {
        val duckstation = definition("duckstation")
        val ff7 = GameIdentity("psx", "SCUS-94163", "SCUS-94163", "SCUS-94163", 0)
        val folder = { relative: String -> "/data/root/$relative" }
        // A relative card is below the card folder. An absolute one is used as it is.
        val files =
            mapOf(
                "SCUS-94163.ini" to "[MemoryCards]\nCard1Type = Shared\nCard1Path = ff7.mcd\nCard2Path = /sd/two.mcd\n",
                "SLUS-00594.ini" to "[MemoryCards]\nCard1Path = other.mcd\n",
            )
        assertEquals(
            mapOf(
                "memcards/shared_card_1.mcd" to "/data/root/memcards/ff7.mcd",
                "memcards/shared_card_2.mcd" to "/sd/two.mcd",
            ),
            duckstation.gameRedirects(files, ff7, folder),
        )
        // A game whose settings say nothing about its cards keeps them where they are.
        assertEquals(
            emptyMap(),
            duckstation.gameRedirects(mapOf("SCUS-94163.ini" to "[Display]\nScale = 2\n"), ff7, folder),
        )
    }

    @Test
    fun dolphinFallsBackToItsOldFolderOnlyWhenItsOwnIsEmpty() {
        val dolphin = definition("dolphin")
        assertEquals(listOf("{android_data}/files", "{shared}/dolphin-emu"), dolphin.saveRoot)
        assertTrue(dolphin.skipEmptyRoots)
    }

    @Test
    fun peanutsReadsItsGlobalAndPerGameSaveFolders() {
        val folders = checkNotNull(definition("peanuts").saveFolders)
        val global =
            folders.places
                .single { it.at == "saves" }
                .from
                .single()
        assertEquals("{app_data}/shared_prefs/peanuts.xml", global.file)
        assertEquals("/storage/SD/saves/switch", global.rootFrom(prefs("save_dir" to "/storage/SD/saves/switch")))
        val perGame = checkNotNull(folders.perGame)
        assertEquals("{app_data}/shared_prefs/launcher.xml", perGame.file)
        assertEquals(
            mapOf("0100A" to "/storage/SD/zelda"),
            perGame.read(prefs("folder_save_0100A" to "/storage/SD/zelda", "folder_pack_0100A" to "/storage/SD/p")),
        )
    }

    @Test
    fun asterwakeAndBananaNativeKeepPeanutsSaves() {
        val apps =
            listOf(
                "asterwake" to listOf("dev.asterwake.android"),
                "banana-native" to listOf("dev.bananative.android", "dev.bananative.app"),
            )
        for ((id, packages) in apps) {
            val definition = definition(id)
            assertEquals(packages, definition.packages)
            assertEquals(listOf("switch-2", "switch"), definition.platforms)
            assertEquals("peanuts", definition.layout)
            assertEquals(listOf("{android_data}/files", "{app_data}/files"), definition.saveRoot)
            assertEquals(listOf("nup", "nsp"), definition.extensions["switch"]?.take(2))
            assertEquals("folder_save_", definition.saveFolders?.perGame?.keyPrefix)
        }
    }

    @Test
    fun ppssppDuoReadsItsMemoryStickFolder() {
        val duo = definition("ppsspp")
        assertEquals("PPSSPP Duo", duo.names["org.ppsspp.ppssppduo"])
        assertEquals("ppsspp_standalone", duo.layout)
        val tree = "6B10-F074%3Aroms%2Fpsp"
        val link = "content://com.android.externalstorage.documents/tree/$tree/document/$tree"
        // PPSSPP compares the whole path below the card, so it makes a PSP folder in this one.
        val source = duo.saveRootFrom.first()
        assertEquals("/storage/6B10-F074/roms/psp", source.rootFrom("$link\n"))
        val top = "content://com.android.externalstorage.documents/tree/6B10-F074%3Apsp"
        assertEquals("/storage/6B10-F074", source.rootFrom("$top/document/6B10-F074%3Apsp"))
        assertEquals("/storage/6B10-F074/roms", source.rootFrom("/storage/6B10-F074/roms/psp/"))
    }

    @Test
    fun flycastStatesHaveASlotOnlyAfterAnUnderscore() {
        val rule = definition("flycast").states.single()
        val slots = { file: String, stem: String ->
            rule.matches(file, GameIdentity("dreamcast", "MK-51000", "MK-51000", "MK-51000", 0), stem)
        }
        assertEquals(0, slots("Sonic.state", "Sonic"))
        assertEquals(0, slots("Shenmue 2.state", "Shenmue 2"))
        assertEquals(12, slots("Sonic_12.state", "Sonic"))
        assertEquals(0, slots("Sonic_123.state", "Sonic_123"))
        assertNull(slots("Sonic_2.state.net", "Sonic"))
    }

    @Test
    fun watermelondsReadsMelonDsSaveSettings() {
        val melon = definition("watermelonds")
        assertEquals("me.magnum.melondualds", melon.packages.first())
        assertEquals("melonds", melon.layout)
        assertEquals(listOf("nds"), melon.extensions["nds"])
        assertEquals(
            FileSaves(
                "{app_data}/shared_prefs/{package}_preferences.xml",
                "use_rom_dir",
                mapOf("false" to SavePlace.CHOSEN),
                folderKey = "sram_dir",
                appFolder = "{android_data}/files/saves",
                otherLayout = OtherLayout("save_file_use_srm_extension", "libretro"),
                stateLocationKey = "save_state_location",
                searchDirsKey = "rom_search_dirs",
            ),
            melon.fileSaves,
        )
        val game = GameIdentity("nds", "Kart (USA)", "Kart (USA)", "Kart (USA)", 0)
        assertEquals(3, melon.states.single().matches("Kart (USA).ml3", game, "Kart (USA)"))
        assertNull(melon.states.single().matches("Kart (USA).sav", game, "Kart (USA)"))
    }

    @Test
    fun hakuxKeepsItsDriveAsFolders() {
        val hakux = definition("hakux")
        assertEquals(listOf("com.rfandango.haku_x", "com.xboxmali.emulator.debug"), hakux.packages)
        assertEquals("hakux", hakux.layout)
        assertEquals(listOf("xbox"), hakux.platforms)
        assertEquals(listOf("iso", "xiso"), hakux.extensions["xbox"])
        assertEquals(listOf("{app_data}/files/native/hdd/Partition1"), hakux.saveRoot)
    }

    @Test
    fun retroarchStatesAreNamedAfterTheRom() {
        val rule = definition("retroarch").states.single()
        val game = GameIdentity("gba", "AGBQUEST", "AGBQUEST", "AGBQUEST", 0)
        assertEquals(0, rule.matches("Quest (USA).state", game, "Quest (USA)"))
        assertEquals(3, rule.matches("Quest (USA).state3", game, "Quest (USA)"))
        assertNull(rule.matches("Quest (USA).state.auto", game, "Quest (USA)"))
        assertNull(rule.matches("Quest (USA) II.state1", game, "Quest (USA)"))
    }

    @Test
    fun retroarchSyncsPerCore() {
        val retroarch = definition("retroarch")
        assertEquals(
            listOf("com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32", "com.retroarch.quest"),
            retroarch.packages,
        )
        assertEquals(listOf("{android_data}/files", "{app_data}/files"), retroarch.saveRoot)
        assertTrue(retroarch.perCore)
        assertEquals(listOf("md", "gen", "smd"), retroarch.extensions["genesis"])
    }

    @Test
    fun aWiiWareStateMatchesByTheSecondHalfOfItsId() {
        val ware = GameIdentity("wii", "0001000157414C45", "WALE", "WALE", 0)
        assertEquals(1, definition("dolphin").states.single().matches("WALE01.s01", ware))
    }
}
