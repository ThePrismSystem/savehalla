package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.foldersOf
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.definitions.sharingAnyFolder
import io.github.theprismsystem.savehalla.core.filesaves.FileSavePlanner
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Apps that have some of their games in places and layouts of their own. */
class PartsSyncTest : ShippedSyncFixture() {
    private val emerald = GameIdentity("gba", "BPEE", "BPEE", "BPEE", 0)
    private val platinum = GameIdentity("nds", "43505545", "CPUE", "CPUE", 0)
    private val pokemonX = GameIdentity("3ds", "0004000000055D00", "00040000/00055D00", "0004000000055D00", 0)
    private val galaxy = GameIdentity("wii", "524D4745", "00010000/524d4745", "RMGE", 0, maker = "01")
    private val files = "/data/data/$WIIDS/files"

    /** Syncs [pkg] and gives each request by the layout of its save. */
    private fun byLayout(pkg: String) = run(pkg).let { requests.associateBy { it.layout } }

    private fun files(listing: List<String>) = listing.filter { !it.endsWith("/") }.toSet()

    @Test
    fun aGameWithAPlaceOfItsOwnSyncsBesideTheOthers() {
        game("galaxy.iso", galaxy)
        game("kart.iso", GameIdentity("wii", "524D4350", "00010004/524d4350", "RMCP", 0), id = 21)
        game("sunshine.iso", GameIdentity("gamecube", "474D5345", "GMSE", "GMSE", 0, maker = "01"), "ngc", id = 22)
        put("$files/WiiCompiled/NAND/title/00010004/524d4350/data/rksys.dat")
        put("$files/galaxy/nand/title/00010000/524d4745/data/GameData.bin")
        put("$files/galaxy/nand_slot1/title/00010000/524d4745/data/GameData.bin")
        put("$files/galaxy/nand/touch_settings.ini")
        put("${data(WIIDS)}/galaxy/GalaxyData/saves/GameData.bin")
        put("${data(WIIDS)}/sms/saves/card-a/super_mario_sunshine.dat")
        val all = byLayout(WIIDS)
        assertEquals(setOf("dolphin_standalone", "wiids-galaxy", "wiids-sunshine"), all.keys)
        assertEquals("kart.iso", all.getValue("dolphin_standalone").contentPath.substringAfterLast('/'))
        val saved = all.getValue("wiids-galaxy")
        assertEquals(galaxy, saved.game)
        assertEquals("$files/galaxy", saved.saveRoot)
        assertEquals(mapOf("saves" to "${data(WIIDS)}/galaxy/GalaxyData/saves"), saved.redirects)
        assertEquals(
            setOf(
                "nand/title/00010000/524d4745/data/GameData.bin",
                "nand_slot1/title/00010000/524d4745/data/GameData.bin",
                "saves/GameData.bin",
            ),
            files(saved.listing).filter { "touch" !in it }.toSet(),
        )
        assertEquals("GMSE", all.getValue("wiids-sunshine").game.saveId)
        // Another emulator that saves there has to wait for this one.
        assertContains(stores.records.read().foldersOf(WIIDS), "${data(WIIDS)}/galaxy/GalaxyData/saves")
        run(WIIDS)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun anotherGameDoesntGetTheSavesOfThePart() {
        game("other.iso", GameIdentity("wii", "524D4750", "00010000/524d4750", "RMGP", 0))
        put("$files/galaxy/nand/title/00010000/524d4745/data/GameData.bin")
        run(WIIDS)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aModWithTheIdOfItsGameDoesntGetItsSave() {
        game("eclipse.iso", GameIdentity("gamecube", "474D5345", "GMSE", "GMSE", 0, maker = "04"), "ngc")
        put("${data(WIIDS)}/sms/saves/card-a/super_mario_sunshine.dat")
        run(WIIDS)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aStoppedRestoreGoesBackToBothPlacesOfAPart() {
        game("galaxy.iso", galaxy)
        val nand = "nand/title/00010000/524d4745/data/GameData.bin"
        put("$files/galaxy/$nand", "before")
        put("${data(WIIDS)}/galaxy/GalaxyData/saves/GameData.bin", "before")
        run(WIIDS)
        val kept =
            runBlocking {
                safetyIn(File(dir, "safety")) { now }
                    .open("galaxy", "$files/galaxy", listOf(nand, "saves/GameData.bin")) { path, into ->
                        val real = path.replace("$files/galaxy/saves", "${data(WIIDS)}/galaxy/GalaxyData/saves")
                        File(at(real)).copyTo(into)
                    }.folder
            }
        KeptCopy(kept).noteWrite("$files/galaxy/$nand", added = false)
        put("$files/galaxy/$nand", "half")
        put("${data(WIIDS)}/galaxy/GalaxyData/saves/GameData.bin", "half")
        val key =
            GameKey(
                WIIDS,
                stores.library
                    .read()
                    .games
                    .single()
                    .path,
            )
        stores.records.update { it.copy(pendingPutBacks = mapOf(key to kept.path)) }
        settings.update { it.copy(watched = setOf(WIIDS)) }
        sync(definitions, forPackage = WIIDS, twoWay = twoWay())
        assertEquals("before", File(at("$files/galaxy/$nand")).readText())
        assertEquals("before", File(at("${data(WIIDS)}/galaxy/GalaxyData/saves/GameData.bin")).readText())
        assertEquals(false, File(at("$files/galaxy/saves")).exists())

        // After a run that stops for new folders, the next one tells what became of a copy.
        kept.deleteRecursively()
        stores.records.update { it.copy(pendingPutBacks = mapOf(key to kept.path), groupFolders = emptyMap()) }
        newFoldersStop = true
        val stopped = assertIs<SyncResult.Skipped>(sync(definitions, forPackage = WIIDS, twoWay = twoWay()))
        assertEquals(SkipReason.NEW_FOLDERS, stopped.reason)
        val ran = assertIs<SyncResult.Ran>(sync(definitions, forPackage = WIIDS, twoWay = twoWay()))
        assertContains(ran.fallback.orEmpty(), "is gone")
    }

    @Test
    fun aGameThatCantBeReadSaysSo() {
        File(games, "x.3ds").writeText("no header")
        roms += rom(20, null, "3ds").copy(fsName = "x.3ds")
        put("$app/n3ds/$CONSOLE/title/00040000/00055d00/data/00000001/main")
        run(DAISY)
        assertEquals(
            listOf(LeftOut.NO_ID),
            stores.records
                .read()
                .leftOut.values
                .toList(),
        )
    }

    @Test
    fun aGameWhoseSaveCanBeOnACardThatIsOutWaitsForIt() {
        game("emerald.gba", emerald)
        put("$SHARED/Later/emerald.sav")
        put("$app/saves/other.sav")
        settings("extra_save_dirs" to "$CARD/Saves\n$SHARED/Later")
        run(DAISY)
        assertEquals(emptyList(), requests)
        assertEquals(
            LeftOut.NO_CARD,
            stores.records
                .read()
                .leftOut.values
                .single(),
        )
        put("$app/saves/emerald.sav")
        assertEquals("$app/saves", collected(DAISY).saveRoot)
        assertEquals(emptyMap(), stores.records.read().leftOut)
    }

    @Test
    fun theFoldersOfAllPartsAreKnownSoThatTwoAppsDontWriteAtOnce() {
        val azahar = "org.azahar_emu.azahar"
        game("x.3ds", pokemonX)
        game("emerald.gba", emerald, id = 21)
        put("$app/saves/emerald.sav")
        put("$SHARED/Azahar/$CONSOLE/title/00040000/00055d00/data/00000001/main")
        settings("n3ds_dir_override" to "$SHARED/Azahar")
        run(DAISY)
        val records = stores.records.read()
        assertEquals(setOf(app, "$app/saves", "$SHARED/Azahar"), records.foldersOf(DAISY))
        val both = records.copy(saveRoots = records.saveRoots + (azahar to "$SHARED/Azahar"))
        val watched = setOf(azahar, DAISY, WIIDS)
        assertEquals(setOf(azahar, DAISY), definitions.sharingAnyFolder(DAISY, watched, both))
        assertEquals(setOf(azahar, DAISY), definitions.sharingAnyFolder(azahar, watched, both))
        assertEquals(setOf(WIIDS), definitions.sharingAnyFolder(WIIDS, watched, both))
    }

    private val app = data(DAISY)

    private fun settings(vararg values: Pair<String, String>) =
        prefs(DAISY, values.joinToString("") { (key, value) -> text(key, value) }, "pokedaisy")

    @Test
    fun aSaveIsInTheFirstFolderThatHasOne() {
        game("emerald.gba", emerald)
        put("$app/saves/other.sav")
        put("$SHARED/RetroArch/saves/emerald.srm")
        settings("extra_save_dirs" to "$SHARED/More\n$SHARED/RetroArch/saves/\n")
        val there = collected(DAISY)
        assertEquals("$SHARED/RetroArch/saves", there.saveRoot)
        assertEquals("mgba", there.layout)
        put("$app/saves/emerald.sav", "own")
        val own = collected(DAISY)
        assertEquals("$app/saves", own.saveRoot)
        assertEquals("mgba_standalone", own.layout)
        put("$SHARED/Saves/emerald.sav", "chosen")
        settings("saves_dir_override" to "$SHARED/Saves")
        assertEquals("$SHARED/Saves", collected(DAISY).saveRoot)
        put("$SHARED/One/emerald.sav", "one")
        settings("saves_dir_override" to "$SHARED/Saves", "romsavedir_emerald.gba" to "$SHARED/One")
        assertEquals("$SHARED/One", collected(DAISY).saveRoot)
    }

    @Test
    fun aGameThatTheAppCopiedToItsOwnFolderSyncs() {
        roms += rom(20, null, "gba").copy(name = "Ruby", fsName = "Ruby (USA).7z")
        put("$app/roms/Ruby (USA).gba")
        put("$app/roms/notes.txt")
        put("$app/saves/Ruby (USA).sav")
        val save = collected(DAISY)
        assertEquals("$app/roms/Ruby (USA).gba", save.contentPath)
        assertEquals("$app/saves", save.saveRoot)
        assertEquals(
            listOf(DAISY),
            stores.library
                .read()
                .games
                .map { it.installedBy },
        )
        run(DAISY)
        assertEquals(emptyList(), requests)
        File(at("$app/roms/Ruby (USA).gba")).delete()
        run(DAISY)
        assertEquals(emptyList(), stores.library.read().games)
    }

    @Test
    fun aDsGameHasItsSaveBesideItFirst() {
        game("platinum.nds", platinum)
        put("$app/saves/platinum.sav")
        assertEquals("$app/saves", collected(DAISY).saveRoot)
        put("${games.path}/platinum.sav", "beside")
        val beside = collected(DAISY)
        assertEquals(games.path, beside.saveRoot)
        assertEquals("melonds", beside.layout)
    }

    @Test
    fun aGameInAnAppsOwnFolderIsNotForOtherApps() {
        val other = "com.seedlessds.app"
        roms += rom(20, null, "nds").copy(name = "Pearl", fsName = "Pearl (USA).7z")
        put("$app/roms/Pearl (USA).nds")
        put("$app/roms/Pearl (USA).sav")
        put("/data/data/$other/shared_prefs/seedless_config.xml", "<map/>")
        collected(DAISY)
        requests.clear()
        run(other)
        assertEquals(emptyList(), requests)
        assertEquals(
            setOf(DAISY),
            stores.library
                .read()
                .games
                .single()
                .savedIn,
        )
    }

    @Test
    fun aGameInstalledInAPs3EmulatorIsForTheOthersToo() {
        val id = GameIdentity("ps3", "NPUB31251", "NPUB31251", "NPUB31251", 0)
        val installed =
            LocalGame("/a/dev_hdd0/game/NPUB31251", 0, 0, "ps3", id, null, isFolder = true, installedBy = "aenu.aps3e")
        val all = DefinitionLoader.loadAll()
        assertTrue(listOf("aps3e", "rpcsx", "armsx3").all { name -> all.single { it.id == name }.plays(installed) })
        val copied = LocalGame("/b/roms/Ruby.gba", 0, 0, "gba", null, null, installedBy = DAISY)
        assertEquals(listOf("pokedaisy"), all.filter { it.plays(copied) }.map { it.id })
    }

    @Test
    fun aChangedGameInTheAppsFolderKeepsItsMarks() {
        put("$app/roms/Ruby (USA).gba")
        run(DAISY)
        stores.library.update { all ->
            all.copy(games = all.games.map { it.copy(savedIn = setOf("x.y"), onlyInRomm = setOf("x.y")) })
        }
        put("$app/roms/Ruby (USA).gba", "a longer game")
        run(DAISY)
        val game =
            stores.library
                .read()
                .games
                .single()
        assertEquals(13, game.size)
        assertEquals(setOf("x.y"), game.savedIn)
        assertEquals(setOf("x.y"), game.onlyInRomm)
    }

    @Test
    fun onlyTheGamesWithASaveCountAsSaved() {
        game("platinum.nds", platinum)
        game("pearl.nds", GameIdentity("nds", "41504145", "APAE", "APAE", 0), id = 21)
        put("${games.path}/platinum.sav")
        put("$app/roms/Ruby (USA).gba")
        put("$app/roms/White (USA).nds")
        put("$app/n3ds/$CONSOLE/title/00040000/001b5000/data/00000001/main")
        collected(DAISY)
        assertEquals(
            listOf("platinum.nds"),
            stores.library
                .read()
                .games
                .filter { DAISY in it.savedIn }
                .map { it.path.substringAfterLast('/') },
        )
    }

    @Test
    fun anAppWithSharedStorageAlsoHasAFolderOfItsOwn() {
        game("emerald.gba", emerald)
        put("/data/data/$DAISY/files/profileInstalled")
        put("$app/saves/emerald.sav")
        assertEquals("$app/saves", collected(DAISY).saveRoot)
    }

    @Test
    fun anAppWithoutSharedStorageHasItsFilesInItsOwn() {
        game("emerald.gba", emerald)
        put("$app/saves/emerald.sav", "old")
        put("/data/data/$DAISY/files/storage-internal")
        put("/data/data/$DAISY/files/saves/emerald.sav")
        assertEquals("/data/data/$DAISY/files/saves", collected(DAISY).saveRoot)
    }

    @Test
    fun otherConsolesAreAsInTheirEmulators() {
        game("x.3ds", pokemonX)
        game("colosseum.iso", GameIdentity("gamecube", "47433645", "GC6E", "GC6E", 0), "ngc", id = 21)
        val save = "$CONSOLE/title/00040000/00055d00/data/00000001/main"
        put("$app/n3ds/$save")
        put("${data(DAISY)}/wii/user/GC/USA/Card A/01-GC6E-pokemon_colosseum.gci")
        val all = byLayout(DAISY)
        assertEquals(setOf("azahar", "dolphin_standalone"), all.keys)
        assertEquals("$app/n3ds", all.getValue("azahar").saveRoot)
        assertEquals("$app/wii/user", all.getValue("dolphin_standalone").saveRoot)
        assertEquals("8", all.getValue("dolphin_standalone").options["SlotA"])
        settings("n3ds_dir_override" to "$SHARED/Azahar")
        run(DAISY)
        assertEquals(emptyList(), requests)
        put("$SHARED/Azahar/$save", "newer")
        assertEquals("$SHARED/Azahar", collected(DAISY).saveRoot)
    }

    @Test
    fun aSaveThatOnlyRommHasGoesWhereTheAppMakesNewOnes() {
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        game("emerald.gba", emerald)
        put("$app/saves/other.sav")
        settings("saves_dir_override" to "$SHARED/Saves")
        put("$SHARED/Saves/other.sav")
        remoteSaves =
            listOf(RommSave(70, "emerald.sav", "autosave", "2026-12-23T10:00:00", "h", 20, "mgba_standalone", "dev-2"))
        settings.update { it.copy(watched = setOf(DAISY)) }
        sync(definitions, forPackage = DAISY, twoWay = twoWay())
        assertEquals("$SHARED/Saves", restored.single().collect.saveRoot)
    }

    private companion object {
        const val WIIDS = "io.github.maddex712.wiids"
        const val DAISY = "com.pokedaisy.app"
        const val CARD = "/storage/1234-5678"
        const val ZEROS = "00000000000000000000000000000000"
        const val CONSOLE = "sdmc/Nintendo 3DS/$ZEROS/$ZEROS"
    }

    @Test
    fun aFolderOnACardThatIsOutIsNotReplacedByTheAppsOwn() {
        game("x.3ds", pokemonX)
        put("$app/n3ds/$CONSOLE/title/00040000/00055d00/data/00000001/main", "older")
        settings("n3ds_dir_override" to "$CARD/Azahar")
        assertContains(assertFailsWith<IOException> { run(DAISY) }.message.orEmpty(), "$CARD/Azahar")
        assertEquals(emptyList(), requests)
    }

    @Test
    fun theFirstRunStopsBeforeItTouchesAFolderThatIsntLocked() {
        newFoldersStop = true
        game("x.3ds", pokemonX)
        put("$SHARED/Azahar/$CONSOLE/title/00040000/00055d00/data/00000001/main")
        put("$app/saves/other.sav")
        settings("n3ds_dir_override" to "$SHARED/Azahar")
        assertEquals(SyncResult.Skipped(SkipReason.NEW_FOLDERS), run(DAISY))
        assertEquals(emptyList(), requests)
        assertContains(stores.records.read().foldersOf(DAISY), "$SHARED/Azahar")
        run(DAISY)
        assertEquals(1, requests.size)
    }

    @Test
    fun aGameInAnArchiveSaysWhyItDoesntSync() {
        val planner = FileSavePlanner(access, definitions.single { DAISY in it.packages }, DAISY)
        val zipped = LocalGame("/g/emerald.zip", 1, 1, "gba", emerald, null)
        val plan = runBlocking { planner.plan(listOf(zipped), app) }
        assertEquals(mapOf(zipped.path to LeftOut.ARCHIVE), plan.leftOut)
    }
}
