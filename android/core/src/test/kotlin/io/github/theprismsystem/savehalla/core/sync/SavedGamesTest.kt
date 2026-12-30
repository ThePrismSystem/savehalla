package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Which game files a sync opens: those a save on the device or in RomM is about. */
class SavedGamesTest : ShippedSyncFixture() {
    private val dolphinPkg = "org.dolphinemu.dolphinemu"
    private val retroArch = "com.retroarch.aarch64"
    private val dolphinHome = "$SHARED/Android/data/$dolphinPkg/files"

    private fun disc(
        file: String,
        code: String,
    ) = File(games, file).also {
        it.writeText("disc $file")
        identities[file] = GameIdentity("gamecube", code, code, code, 0)
    }

    private fun gci(code: String) = put("$dolphinHome/GC/USA/Card A/01-$code-save.gci")

    private fun rom(
        id: Int,
        file: String,
        platform: String,
        titleId: String? = null,
        sizes: Set<Long> = emptySet(),
    ) = CatalogRom(id, file.substringBefore(" ("), file, platform, titleId, emptyList(), null, emptySet(), sizes)

    private fun inRomm(romId: Int) =
        RommSave(romId, "s", "autosave", "2026-12-20T10:00:00", "h", romId, "dolphin", null)

    private fun sha1(file: File) = FileHasher.hash(file).sha1

    private fun syncDolphin(): SyncResult.Ran {
        put("$dolphinHome/Config/Dolphin.ini", "[Core]\nSlotA = 8\n")
        settings.update { it.copy(watched = setOf(dolphinPkg)) }
        return assertIs<SyncResult.Ran>(sync(definitions, forPackage = dolphinPkg))
    }

    private fun found(): Map<String, LocalGame> =
        library
            .read()
            .games
            .filter {
                it.savedIn.isNotEmpty()
            }.associateBy { File(it.path).name }

    private fun listed(name: String) = library.read().games.single { File(it.path).name == name }

    @Test
    fun aCollectionWithoutSavesIsOnlyListed() {
        repeat(30) { disc("Game $it.iso", "GX%02d".format(it)) }
        syncDolphin()
        assertEquals(emptyList(), opened)
        assertEquals(30, library.read().games.size)
        assertTrue(library.read().games.all { it.hashes == null && it.identity == null })
    }

    @Test
    fun theSearchForASavesGameStopsAtTheGame() {
        repeat(30) { disc("Game %02d.iso".format(it), "GX%02d".format(it)) }
        roms += rom(5, "Game 20.iso", "ngc", titleId = "GX20")
        gci("GX20")
        assertIs<BackupOutcome.Done>(syncDolphin().outcome)
        // RomM's title for the ID names the file to try first.
        assertEquals(listOf("Game 20.iso"), opened.distinct())
        assertEquals(setOf("Game 20.iso"), found().keys)
        assertNotNull(listed("Game 20.iso").hashes)
        assertEquals("GX20", requests.single().game.titleId)
    }

    @Test
    fun aSaveRommKnowsNothingOfStillFindsItsGame() {
        repeat(5) { disc("Game $it.iso", "GX0$it") }
        gci("GX04")
        syncDolphin()
        assertEquals(setOf("Game 4.iso"), found().keys)
        assertNull(listed("Game 1.iso").hashes, "an ID read on the way needs no hash")
    }

    @Test
    fun whatWasReadIsNotReadAgain() {
        repeat(5) { disc("Game $it.iso", "GX0$it") }
        gci("GX04")
        gci("GONE")
        syncDolphin()
        opened.clear()
        syncDolphin()
        assertEquals(emptyList(), opened)
    }

    @Test
    fun aSaveInRommFindsItsGameByTitle() {
        repeat(5) { disc("Game $it.iso", "GX0$it") }
        roms += rom(9, "Game 3 (USA).iso", "ngc", titleId = "GX03")
        remoteSaves = listOf(inRomm(9))
        syncDolphin()
        assertEquals(listOf("Game 3.iso"), opened.distinct())
        assertEquals(setOf("Game 3.iso"), found().keys)
    }

    @Test
    fun aSaveInRommFindsARenamedGameBySizeThenHash() {
        val renamed = disc("renamed.gcm", "X").also { identities.remove(it.name) }
        repeat(5) { disc("Another $it.iso", "GX0$it") }
        roms += rom(9, "Quest.iso", "ngc", sizes = setOf(renamed.length())).copy(hashes = setOf(sha1(renamed)))
        remoteSaves = listOf(inRomm(9))
        syncDolphin()
        assertEquals(setOf("renamed.gcm"), found().keys)
        assertNull(listed("Another 1.iso").hashes)
    }

    @Test
    fun aSaveInRommFindsARenamedGameById() {
        repeat(5) { disc("Other $it.iso", "GX0$it") }
        roms += rom(9, "Quest.rvz", "ngc", titleId = "GX02", sizes = setOf(1L))
        remoteSaves = listOf(inRomm(9))
        syncDolphin()
        assertEquals(setOf("Other 2.iso"), found().keys)
        assertNull(listed("Other 1.iso").hashes)
    }

    @Test
    fun aGameRommKeepsInAnArchiveIsFoundByHash() {
        val renamed = disc("renamed.gcm", "X").also { identities.remove(it.name) }
        roms += rom(9, "Quest.zip", "ngc", sizes = setOf(1L)).copy(hashes = setOf(sha1(renamed)))
        remoteSaves = listOf(inRomm(9))
        syncDolphin()
        assertEquals(setOf("renamed.gcm"), found().keys)
    }

    @Test
    fun aSaveInRommOfAGameThatIsNotHereChangesNothing() {
        disc("Game 1.iso", "GX01")
        roms += rom(9, "Quest.iso", "ngc", titleId = "ZZ99", sizes = setOf(1L))
        remoteSaves = listOf(inRomm(9))
        syncDolphin()
        assertEquals(emptySet(), found().keys)
        // Added later, it's found at the next listing.
        disc("Quest.iso", "ZZ99")
        now += DAY
        syncDolphin()
        assertEquals(setOf("Quest.iso"), found().keys)
    }

    @Test
    fun theLastListOfSavesCountsWhileRommCannotGiveOne() {
        disc("Game 1.iso", "GX01")
        roms += rom(9, "Game 1.iso", "ngc", titleId = "GX01")
        remoteSaves = listOf(inRomm(9))
        syncDolphin()
        savedFailure = RommException.Unreachable(IOException("down"))
        syncDolphin()
        assertEquals(setOf("Game 1.iso"), found().keys)
    }

    @Test
    fun aGameWhoseSaveIsGoneIsNoLongerShown() {
        disc("Game 1.iso", "GX01")
        gci("GX01")
        syncDolphin()
        assertEquals(setOf("Game 1.iso"), found().keys)
        File(at("$dolphinHome/GC/USA/Card A/01-GX01-save.gci")).delete()
        syncDolphin()
        assertEquals(emptySet(), found().keys)
    }

    @Test
    fun anotherFileOfTheSameGameIsOpenedToo() {
        val good = disc("Game 1 (USA).iso", "GX01")
        disc("Game 1 (Hack).iso", "GX01")
        repeat(3) { disc("Other $it.iso", "GY0$it") }
        roms +=
            rom(9, "Game 1.iso", "ngc", titleId = "GX01", sizes = setOf(good.length())).copy(hashes = setOf(sha1(good)))
        remoteSaves = listOf(inRomm(9))
        syncDolphin()
        assertEquals(setOf("Game 1 (USA).iso", "Game 1 (Hack).iso"), found().keys)
        assertEquals(setOf("Game 1 (USA).iso", "Game 1 (Hack).iso"), opened.toSet())
    }

    @Test
    fun aHackRommDoesntHaveDoesNotHideTheOriginal() {
        disc("A renamed hack.iso", "GX01")
        val original = disc("Game 1 (USA).iso", "GX01")
        gci("GX01")
        // RomM has no ID for the game, so nothing says which file to read first.
        roms += rom(9, "Quest.iso", "ngc").copy(hashes = setOf(sha1(original)))
        syncDolphin()
        assertEquals(setOf("A renamed hack.iso", "Game 1 (USA).iso"), found().keys)
        assertEquals(listOf(original.path), requests.map { it.contentPath })
        opened.clear()
        syncDolphin()
        assertEquals(emptyList(), opened)
    }

    @Test
    fun anAnswerFindsItsGame() {
        val odd = disc("odd.gcm", "X").also { identities.remove(it.name) }
        disc("Game 1.iso", "GX01")
        roms += rom(9, "Quest.iso", "ngc", sizes = setOf(1L))
        remoteSaves = listOf(inRomm(9))
        stores.answers.update { it.copy(byPath = mapOf(odd.path to 9)) }
        syncDolphin()
        assertEquals(setOf("odd.gcm"), found().keys)
    }

    @Test
    fun retroArchSavesFindTheirGamesByNameAlone() {
        val home = "$SHARED/RetroArch"
        val app = "/data/data/$retroArch"
        put("$SHARED/Android/data/$retroArch/files/retroarch.cfg", "savefile_directory = \"$home/saves\"\n")
        put("$app/info/mgba_libretro.info", "corename = \"mGBA\"\n")
        put("$home/saves/mGBA/Cart 7.srm")
        put("$home/saves/mGBA/Cart 99.srm")
        val names = List(20) { "Cart $it.gba" }
        names.forEach { File(games, it).writeText(it) }
        val items =
            names.joinToString(
                ",",
            ) { """{"path":"${games.path}/$it","core_path":"/c/mgba_libretro_android.so"}""" }
        put("$app/content_history.lpl", """{"items":[$items]}""")
        settings.update { it.copy(watched = setOf(retroArch)) }
        sync(definitions, forPackage = retroArch)
        assertEquals(setOf("Cart 7.gba"), found().keys)
        assertEquals(setOf("Cart 7.gba"), opened.toSet())
    }

    @Test
    fun aSaveNobodyOwnsPointsToTheGamesWithoutAnId() {
        File(games, "mystery.gcm").writeText("mystery")
        disc("Game 1.iso", "GX01")
        gci("GX77")
        syncDolphin()
        assertEquals(setOf("mystery.gcm"), found().keys)
    }

    @Test
    fun aWiisOwnFilesAskForNoGame() {
        disc("Game 1.iso", "GX01")
        put("$dolphinHome/Wii/title/00000001/00000002/data/setting.txt")
        put("$dolphinHome/Wii/shared2/sys/SYSCONF")
        syncDolphin()
        assertEquals(emptyList(), opened)
    }

    @Test
    fun aStateFindsItsGame() {
        repeat(3) { File(games, "Game $it.iso").writeText("game $it") }
        identities["Game 2.iso"] = gshe
        roms += rom(7, "Game 2.iso", "ngc", titleId = gshe.titleId)
        put("$dolphinHome/StateSaves/GSHE01.s01", "state")
        syncDolphin()
        assertEquals(setOf("Game 2.iso"), found().keys)
        assertEquals("GSHE01.s01", states.single().fileName)
    }

    @Test
    fun severalRommGamesForASavedOneAreAsked() {
        val twin = disc("Twin.iso", "GX01")
        val hash = setOf(sha1(twin))
        roms += listOf(rom(8, "A.iso", "ngc").copy(hashes = hash), rom(9, "B.iso", "ngc").copy(hashes = hash))
        gci("GX01")
        assertEquals(listOf(twin.path), syncDolphin().needsAnswer)
    }

    @Test
    fun anotherSystemsGameOfTheSameTitleIsLeftAlone() {
        disc("Game 1.iso", "GX01")
        File(games, "Quest.iso").writeText("a PS2 game")
        identities["Quest.iso"] = GameIdentity("ps2", "SLUS", "SLUS", "SLUS", 0)
        roms += rom(9, "Quest.iso", "ngc", sizes = setOf(1L))
        remoteSaves = listOf(inRomm(9))
        syncDolphin()
        assertEquals(emptySet(), found().keys)
        assertEquals("ps2", listed("Quest.iso").platform)
    }

    /** An older version took the first letters of any disc for a GameCube game's ID. */
    @Test
    fun aGameWithAWrongIdFromBeforeIsReadAgain() {
        val disc = disc("Game 1.ciso", "GX01")
        library.update {
            val wrong = GameIdentity("gamecube", "4349534F", "CISO", "CISO", 0)
            val before =
                LocalGame(disc.path, disc.length(), disc.lastModified(), "gamecube", wrong, null, identifiedBy = "old")
            it.copy(games = listOf(before))
        }
        gci("GX01")
        syncDolphin()
        assertEquals(setOf("Game 1.ciso"), found().keys)
    }

    private val peanuts = "dev.nxnative.android.peanuts"
    private val peanutsSaves = "$SHARED/Android/data/$peanuts/files/saves"

    private fun switchGame(
        file: String,
        id: String,
        serial: String = id,
    ) {
        File(games, file).writeText("switch $file")
        if (id.isNotEmpty()) identities[file] = GameIdentity("switch", id, id, serial, 0)
    }

    /** The serial of the update of the game [id], and of a DLC of it. */
    private fun update(id: String) = id.dropLast(3) + "800"

    private fun dlc(id: String) = "%016X".format(id.toLong(16) + 0x1001)

    private fun syncPeanuts(): SyncResult.Ran {
        settings.update { it.copy(watched = setOf(peanuts)) }
        return assertIs<SyncResult.Ran>(sync(definitions, forPackage = peanuts))
    }

    @Test
    fun aLockFileIsNoSave() {
        switchGame("mystery.nsp", "")
        put("$peanutsSaves/$ZELDA.lock", "")
        put("$peanutsSaves/$ZELDA.work/save.dat")
        syncPeanuts()
        assertEquals(emptySet(), found().keys)
        assertEquals(emptyList(), opened)
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(setOf("mystery.nsp"), found().keys)
    }

    @Test
    fun aSwitchUpdateOrDlcIsNoGame() {
        switchGame("Zelda.nsp", ZELDA)
        switchGame("Zelda [Update].nsp", ZELDA, update(ZELDA))
        roms += rom(9, "Zelda.nsp", "switch", titleId = ZELDA)
        put("$peanutsSaves/$ZELDA/save.dat")
        // One from before SaveHalla knew the difference.
        syncPeanuts()
        assertEquals(setOf("Zelda.nsp"), found().keys)
        assertEquals(listOf(File(games, "Zelda.nsp").path), requests.map { it.contentPath })
        val update = File(games, "Zelda [Update].nsp").path
        records.update { it.copy(games = it.games + (GameKey(peanuts, update) to GameRecord(9))) }
        assertEquals(listOf("Zelda.nsp"), library.read().withSaves(records.read()).map { File(it.path).name })
    }

    @Test
    fun anUpdateNamesTheGameWhoseFileCannot() {
        switchGame("Mario Kart 8 Deluxe.xci", "")
        switchGame("Mario Kart 8 Deluxe [${update(ZELDA)}][v1].nsp", ZELDA, update(ZELDA))
        switchGame("Mario Kart 8 Deluxe [Wave 1-6][010015200002300x].nsp", ZELDA, dlc(ZELDA))
        roms += rom(9, "Mario Kart 8 Deluxe.xci", "switch")
        put("$peanutsSaves/$ZELDA/save.dat")
        val ran = syncPeanuts()
        assertEquals(emptyList(), ran.needsAnswer)
        assertEquals(setOf("Mario Kart 8 Deluxe.xci"), found().keys)
        assertEquals(ZELDA, requests.single().game.titleId)
        assertEquals(listOf(9), saves.map { it.romId })
    }

    @Test
    fun anUpdateWithAReleaseNameNamesItsGameToo() {
        switchGame("Kirby and the Forgotten Land.xci", "")
        switchGame("v-kirby_and_the_forgotten_land_v65536.nsp", ZELDA, update(ZELDA))
        roms += rom(9, "Kirby and the Forgotten Land.xci", "switch")
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(listOf(File(games, "Kirby and the Forgotten Land.xci").path), requests.map { it.contentPath })
    }

    @Test
    fun anUpdateInRommNamesTheGameToo() {
        switchGame("Kirby and the Forgotten Land.xci", "")
        roms += rom(9, "Kirby and the Forgotten Land.xci", "switch")
        roms += rom(8, "Kirby and the Forgotten Land [${update(ZELDA)}][v1].nsp", "switch")
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(listOf(9), saves.map { it.romId })
    }

    @Test
    fun aGameIsNamedByTheIdInItsFileName() {
        switchGame("n-sonic [$ZELDA].nsp", "")
        roms += rom(9, "n-sonic [$ZELDA].nsp", "switch")
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(listOf(9), saves.map { it.romId })
    }

    @Test
    fun updatesOfTwoGamesWithOneNameNameNeither() {
        switchGame("Kirby.xci", "")
        switchGame("Kirby [a].nsp", ZELDA, update(ZELDA))
        switchGame("Kirby [b].nsp", "0100152000022000", "0100152000022800")
        put("$peanutsSaves/$ZELDA/save.dat")
        put("$peanutsSaves/0100152000022000/save.dat")
        syncPeanuts()
        assertEquals(emptyList(), requests)
    }

    /** What an older version noted of the update goes to the game, so it isn't asked about or sent again. */
    @Test
    fun whatWasSyncedAsAnUpdateGoesToItsGame() {
        switchGame("Zelda.nsp", ZELDA)
        switchGame("Zelda [Update].nsp", ZELDA, update(ZELDA))
        roms += rom(9, "Zelda.nsp", "switch", titleId = ZELDA)
        put("$peanutsSaves/$ZELDA/save.dat")
        val update = GameKey(peanuts, File(games, "Zelda [Update].nsp").path)
        val conflict = Conflict(update.path, 9, peanuts)
        records.update {
            it.copy(
                games = mapOf(update to GameRecord(9, pkg = peanuts, uploadedAtMs = 5)),
                conflicts = mapOf(conflict.key to conflict),
            )
        }
        syncPeanuts()
        assertEquals(
            setOf("Zelda.nsp"),
            records
                .read()
                .games.keys
                .map { File(it.path).name }
                .toSet(),
        )
        assertEquals(emptyMap(), records.read().conflicts)
        syncPeanuts()
        assertEquals(1, records.read().games.size)
    }

    /** Sigil gives the ID of the update in a file that holds the game and its update. */
    @Test
    fun anUpdateStandsInForAGameWithoutAFile() {
        switchGame("Zelda [Merged].nsp", ZELDA, update(ZELDA))
        switchGame("Zelda [DLC].nsp", ZELDA, dlc(ZELDA))
        roms += rom(9, "Zelda.nsp", "switch", titleId = ZELDA)
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(listOf(9), saves.map { it.romId })
        assertEquals(setOf("Zelda [Merged].nsp"), found().keys)
        assertEquals(1, library.read().withSaves(records.read()).size)
        // The game turns up, so its file takes over, with what was synced.
        switchGame("Zelda.nsp", ZELDA)
        now += DAY
        syncPeanuts()
        assertEquals(setOf("Zelda.nsp"), found().keys)
        assertEquals(
            setOf("Zelda.nsp"),
            records
                .read()
                .games.keys
                .map { File(it.path).name }
                .toSet(),
        )
        assertEquals(1, saves.size)
        assertTrue(library.read().games.none { it.standsIn })
    }

    @Test
    fun anUpdateStandsInForAGameWithAnotherName() {
        switchGame("MK8D.xci", "")
        switchGame("Mario Kart [${update(ZELDA)}].nsp", ZELDA, update(ZELDA))
        roms += rom(9, "Mario Kart [$ZELDA].nsp", "switch")
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(listOf(9), saves.map { it.romId })
    }

    @Test
    fun anUpdateStandsInForASaveOnlyRommHas() {
        switchGame("Zelda [Merged].nsp", ZELDA, update(ZELDA))
        switchGame("Mario.nsp", "0100152000022000")
        roms += rom(9, "Zelda.nsp", "switch", titleId = ZELDA)
        remoteSaves += inRomm(9)
        put("$peanutsSaves/0100152000022000/save.dat")
        syncPeanuts()
        assertEquals(setOf("Zelda [Merged].nsp", "Mario.nsp"), found().keys)
    }

    /** An older version sent the save to the update's entry in RomM. */
    @Test
    fun anUpdateDoesNotStandInForAFileOfItsTitle() {
        switchGame("Kirby and the Forgotten Land.xci", "")
        switchGame("v-kirby_and_the_forgotten_land_v65536.nsp", ZELDA, update(ZELDA))
        switchGame("Mario.nsp", "0100152000022000")
        roms += rom(9, "Kirby and the Forgotten Land.xci", "switch")
        roms += rom(8, "v-kirby_and_the_forgotten_land_v65536.nsp", "switch")
        remoteSaves += inRomm(8)
        put("$peanutsSaves/0100152000022000/save.dat")
        syncPeanuts()
        assertEquals(setOf("Mario.nsp"), found().keys)
    }

    @Test
    fun aNameLikeAReleaseIsAlsoReadAsItIs() {
        for (name in listOf("pac-man_world_re_pac.xci", "v-kirby_and_the_forgotten_land.xci")) {
            File(games, name).delete()
            switchGame(name, "")
            roms.clear()
            roms += CatalogRom(9, null, name, "switch", ZELDA, emptyList(), null, emptySet())
            put("$peanutsSaves/$ZELDA/save.dat", name)
            now += DAY
            saves.clear()
            syncPeanuts()
            assertEquals(listOf(9), saves.map { it.romId }, name)
            File(games, name).delete()
        }
    }

    @Test
    fun theRegionAndTheSaveTellWhichIdATitleHas() {
        switchGame("Kirby (USA).xci", "")
        roms += rom(9, "Kirby (USA).xci", "switch", titleId = ZELDA)
        roms += rom(8, "Kirby (Japan).xci", "switch", titleId = "0100152000022000")
        put("$peanutsSaves/$ZELDA/save.dat")
        put("$peanutsSaves/0100152000022000/save.dat")
        syncPeanuts()
        assertEquals(listOf(9), saves.map { it.romId })
    }

    /** The older record names the game in RomM, the newer one the update there. */
    @Test
    fun theRecordOfTheSameRommGameIsKept() {
        switchGame("Zelda.nsp", ZELDA)
        switchGame("Zelda [Update].nsp", ZELDA, update(ZELDA))
        switchGame("Zelda [DLC].nsp", ZELDA, dlc(ZELDA))
        roms += rom(9, "Zelda.nsp", "switch", titleId = ZELDA)
        put("$peanutsSaves/$ZELDA/save.dat")
        records.update {
            it.copy(
                games =
                    mapOf(
                        GameKey(peanuts, File(games, "Zelda [Update].nsp").path) to
                            GameRecord(9, pkg = peanuts, uploadedAtMs = 5, emulatorVersion = "old"),
                        GameKey(peanuts, File(games, "Zelda [DLC].nsp").path) to
                            GameRecord(7, pkg = peanuts, uploadedAtMs = 6, emulatorVersion = "other"),
                    ),
            )
        }
        stores.giveAddOnsToTheirGames(peanuts, listOf(target("Zelda.nsp")))
        assertEquals(
            listOf("old"),
            records
                .read()
                .games.values
                .map { it.emulatorVersion },
        )
    }

    private fun target(name: String): GameTarget {
        val path = File(games, name).path
        val files = games.listFiles().orEmpty().map { LocalGame(it.path, 1, 1, "switch", identities[it.name], null) }
        library.update { it.copy(games = files) }
        return GameTarget(files.single { it.path == path }, 9, path)
    }

    @Test
    fun aQuestionAboutAnUpdateIsTakenBack() {
        switchGame("Zelda.nsp", ZELDA)
        switchGame("Zelda [Update].nsp", ZELDA, update(ZELDA))
        put("$peanutsSaves/$ZELDA/save.dat")
        val conflict = Conflict(File(games, "Zelda [Update].nsp").path, 9, peanuts)
        records.update { it.copy(conflicts = mapOf(conflict.key to conflict)) }
        syncPeanuts()
        assertEquals(emptyMap(), records.read().conflicts)
    }

    /** The titles tell nothing, as RomM knows no ID for one, and the ID of the other is on no save. */
    @Test
    fun aTitleWithoutTheIdOfASaveNamesNoGame() {
        switchGame("Kirby.xci", "")
        switchGame("Mario.xci", "")
        switchGame("Yoshi.xci", "")
        roms += rom(9, "Kirby.xci", "switch")
        roms += rom(8, "Mario [0100152000022000].xci", "switch")
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(emptyList(), requests)
        assertTrue(library.read().games.all { it.identity == null })
    }

    @Test
    fun whatWasSyncedAsAnUpdateWaitsForItsGame() {
        switchGame("Zelda [Update].nsp", ZELDA, update(ZELDA))
        put("$peanutsSaves/$ZELDA/save.dat")
        val update = GameKey(peanuts, File(games, "Zelda [Update].nsp").path)
        val noted = GameRecord(9, pkg = peanuts, uploadedAtMs = 5)
        records.update { it.copy(games = mapOf(update to noted)) }
        syncPeanuts()
        assertEquals(mapOf(update to noted), records.read().games)
    }

    @Test
    fun aSaveNamesTheGameWhoseFileCannot() {
        switchGame("Mario Kart 8 Deluxe.xci", "")
        roms += rom(9, "Mario Kart 8 Deluxe [$ZELDA].nsp", "switch")
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(ZELDA, requests.single().game.titleId)
        assertEquals(setOf("Mario Kart 8 Deluxe.xci"), found().keys)
        assertNull(records.read().withoutFile[peanuts])
    }

    @Test
    fun twoFilesOfOneNameAreNotGuessedAt() {
        switchGame("Mario Kart 8 Deluxe.xci", "")
        switchGame("Mario Kart 8 Deluxe [US].xci", "")
        roms += rom(9, "Mario Kart 8 Deluxe.nsp", "switch", titleId = ZELDA)
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(emptyList(), requests)
        assertEquals(mapOf(peanuts to listOf("Mario Kart 8 Deluxe.nsp")), records.read().withoutFile)
    }

    @Test
    fun aSaveWhoseGameFileIsNotHereIsNamed() {
        disc("Game 1.iso", "GX01")
        roms += rom(9, "Quest (USA).iso", "ngc", titleId = "GX77")
        roms += rom(8, "Game 1.iso", "ngc", titleId = "GX01")
        gci("GX77")
        gci("GX01")
        gci("ZZ99")
        syncDolphin()
        assertEquals(mapOf(dolphinPkg to listOf("Quest")), records.read().withoutFile)
        disc("Quest.iso", "GX77")
        now += DAY
        syncDolphin()
        assertEquals(emptyMap(), records.read().withoutFile)
    }

    @Test
    fun rommIsReadAgainSoonerForAGameItLacks() {
        disc("Game 1.iso", "GX01")
        gci("GX01")
        syncDolphin()
        assertEquals(1, platformCalls)
        now += 14 * MINUTE
        syncDolphin()
        assertEquals(1, platformCalls)
        roms += rom(9, "Game 1.iso", "ngc", titleId = "GX01")
        now += MINUTE
        syncDolphin()
        assertEquals(2, platformCalls)
        assertEquals("GX01", requests.single().game.titleId)
        now += 20 * MINUTE
        syncDolphin()
        assertEquals(2, platformCalls)
        // The player said RomM lacks it, so there's nothing to look for.
        stores.answers.update { it.copy(byPath = mapOf(File(games, "Game 1.iso").path to null)) }
        now += 20 * MINUTE
        syncDolphin()
        assertEquals(2, platformCalls)
    }

    @Test
    fun anEmulatorThatMayNotOpenItsFolderAnyMoreIsNamed() {
        val azahar = "org.azahar_emu.azahar"
        val link = "content://com.android.externalstorage.documents/tree/primary%3AAzahar"
        val source = definitions.single { it.id == "azahar" }.saveRootFrom.first()
        prefs(azahar, text(checkNotNull(source.key), link))
        put("$SHARED/Azahar/sdmc/x")
        settings.update { it.copy(watched = setOf(azahar)) }
        val note = { assertIs<SyncResult.Ran>(sync(definitions, forPackage = azahar)).fallback }
        assertNull(note())
        grants = FolderGrants(emptySet(), allFiles = false)
        assertEquals("Azahar can't open $SHARED/Azahar any more. Choose that folder again in its settings.", note())
        grants = FolderGrants(emptySet(), allFiles = true)
        assertNull(note())
        grants = FolderGrants(setOf(link), allFiles = false)
        assertNull(note())
    }
}

private const val ZELDA = "0100F2C0115B6000"
private const val MINUTE = 60_000L
