package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlin.test.Test
import kotlin.test.assertEquals

/** Apps that have some of their games in places and layouts of their own. */
class PartsSyncTest : ShippedSyncFixture() {
    private val emerald = GameIdentity("gba", "BPEE", "BPEE", "BPEE", 0)
    private val platinum = GameIdentity("nds", "43505545", "CPUE", "CPUE", 0)
    private val pokemonX = GameIdentity("3ds", "0004000000055D00", "00040000/00055D00", "0004000000055D00", 0)
    private val galaxy = GameIdentity("wii", "524D4745", "00010000/524d4745", "RMGE", 0)
    private val files = "/data/data/$WIIDS/files"

    /** Syncs [pkg] and gives each request by the layout of its save. */
    private fun byLayout(pkg: String) = run(pkg).let { requests.associateBy { it.layout } }

    private fun files(listing: List<String>) = listing.filter { !it.endsWith("/") }.toSet()

    @Test
    fun aGameWithAPlaceOfItsOwnSyncsBesideTheOthers() {
        game("galaxy.iso", galaxy)
        game("kart.iso", GameIdentity("wii", "524D4350", "00010004/524d4350", "RMCP", 0), id = 21)
        game("sunshine.iso", GameIdentity("gamecube", "474D5345", "GMSE", "GMSE", 0), "ngc", id = 22)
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
        put("$app/wii/user/GC/USA/Card A/01-GC6E-pokemon_colosseum.gci")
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
        const val ZEROS = "00000000000000000000000000000000"
        const val CONSOLE = "sdmc/Nintendo 3DS/$ZEROS/$ZEROS"
    }
}
