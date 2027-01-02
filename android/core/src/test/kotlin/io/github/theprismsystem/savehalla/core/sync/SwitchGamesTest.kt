package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Which file a Switch save belongs to, with updates, DLC and files without a readable ID around. */
class SwitchGamesTest : ShippedSyncFixture() {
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

    private fun found(): Map<String, LocalGame> =
        library
            .read()
            .games
            .filter {
                it.savedIn.isNotEmpty()
            }.associateBy { File(it.path).name }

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

    /** In two-way sync, the games that only RomM has a save of count too. */
    private fun syncPeanuts(mode: SyncMode = SyncMode.TWO_WAY): SyncResult.Ran {
        settings.update { it.copy(watched = setOf(peanuts), mode = mode) }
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

    /** Each would have a record, and send every save a second time. */
    @Test
    fun aLargerUpdateDoesNotReplaceTheOneThatStandsIn() {
        switchGame("Zelda [v1].nsp", ZELDA, update(ZELDA))
        roms += rom(9, "Zelda.nsp", "switch", titleId = ZELDA)
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        switchGame("Zelda [v2, larger].nsp", ZELDA, update(ZELDA))
        now += DAY
        syncPeanuts()
        assertEquals(setOf("Zelda [v1].nsp"), found().keys)
        assertEquals(
            listOf("Zelda [v1].nsp"),
            library
                .read()
                .games
                .filter { it.standsIn }
                .map { File(it.path).name },
        )
        assertEquals(1, records.read().games.size)
    }

    /** Two emulators sync at once, and the other one takes the update for its game while this one reads it. */
    @Test
    fun whatAnotherSyncTookForAGameStays() {
        switchGame("Zelda [Update].nsp", ZELDA, update(ZELDA))
        val file = File(games, "Zelda [Update].nsp")
        val unread = LocalGame(file.path, file.length(), file.lastModified(), "switch", null, null)
        library.update { it.copy(games = listOf(unread)) }
        val reader = LibraryScanner(definitions, identifier).reader
        val shelf = GameShelf(library, reader, definitions.first { peanuts in it.packages })
        shelf.identify(unread)
        library.update { all -> all.copy(games = listOf(reader.identify(unread).copy(standsIn = true))) }
        shelf.save(peanuts, emptySet())
        assertTrue(
            library
                .read()
                .games
                .single()
                .standsIn,
        )
    }

    /** The game's file was away, and its update stood in. */
    @Test
    fun theNewerRecordOfAGameIsKept() {
        switchGame("Zelda.nsp", ZELDA)
        switchGame("Zelda [Update].nsp", ZELDA, update(ZELDA))
        val key = { name: String -> GameKey(peanuts, File(games, name).path) }
        for ((own, others) in listOf(5L to 6L, 6L to 5L)) {
            records.update {
                it.copy(
                    games =
                        mapOf(
                            key("Zelda.nsp") to GameRecord(9, uploadedAtMs = own),
                            key("Zelda [Update].nsp") to GameRecord(9, uploadedAtMs = others),
                        ),
                )
            }
            stores.giveAddOnsToTheirGames(peanuts, listOf(target("Zelda.nsp")))
            assertEquals(mapOf(key("Zelda.nsp") to GameRecord(9, uploadedAtMs = 6)), records.read().games)
        }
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

    /** Another game's save is no reason to say that this one's saves can't be told. */
    @Test
    fun aGameWhoseIdOnlyRommKnowsIsNotSaidToBeUnreadable() {
        switchGame("13 Sentinels.xci", "")
        switchGame("Resident Evil.xci", "")
        roms += rom(9, "13 Sentinels [$ZELDA]", "switch", titleId = ZELDA)
        roms += rom(8, "Resident Evil", "switch")
        put("$peanutsSaves/0100152000022000/save.dat")
        syncPeanuts()
        val unread = GameKey(peanuts, File(games, "Resident Evil.xci").path)
        assertEquals(mapOf(unread to LeftOut.NO_ID), records.read().leftOut)
    }

    @Test
    fun aSaveOnlyRommHasFindsItsGameByRommsId() {
        switchGame("13 Sentinels.xci", "")
        roms += rom(9, "13 Sentinels [$ZELDA]", "switch", titleId = ZELDA)
        remoteSaves += inRomm(9)
        put("$peanutsSaves/0100152000022000/save.dat")
        syncPeanuts()
        assertEquals(ZELDA, found().getValue("13 Sentinels.xci").identity?.titleId)
        assertEquals(emptyMap(), records.read().leftOut)
    }

    /** RomM knows no ID for the USA game, so the ID of the other one would be a guess. */
    @Test
    fun anIdIsNotTakenFromOneOfTwoGames() {
        switchGame("Kirby.xci", "")
        roms += rom(9, "Kirby (Europe).xci", "switch", titleId = ZELDA)
        roms += rom(8, "Kirby (USA).xci", "switch")
        remoteSaves += inRomm(9)
        put("$peanutsSaves/0100152000022000/save.dat")
        syncPeanuts()
        assertTrue(library.read().games.all { it.identity == null })
        // Nor once the player has said which of them it is.
        val path = File(games, "Kirby.xci").path
        stores.answers.update { it.with(path, 8) }
        now += DAY
        syncPeanuts()
        assertTrue(library.read().games.all { it.identity == null })
        assertEquals(mapOf(GameKey(peanuts, path) to LeftOut.NO_ID), records.read().leftOut)
    }

    /** The file can be the game of another region, whose ID RomM doesn't have. */
    @Test
    fun anIdOfARegionTheFileDoesNotNameIsNotTaken() {
        switchGame("Kirby.xci", "")
        roms += rom(9, "Kirby (USA).xci", "switch", titleId = ZELDA)
        put("$peanutsSaves/0100152000022000/save.dat")
        syncPeanuts()
        assertTrue(library.read().games.all { it.identity == null })
        assertEquals(
            setOf(LeftOut.NO_ID),
            records
                .read()
                .leftOut.values
                .toSet(),
        )
    }

    @Test
    fun aWiiUGameIsNamedByRommsIdToo() {
        val cemu = "info.cemu.cemu"
        File(games, "Bayonetta 2 (USA).wua").writeText("wua")
        roms += rom(9, "Bayonetta 2 (US).wua", "wiiu", titleId = "10172600")
        val saves = definitions.first { cemu in it.packages }
        assertEquals("cemu", saves.layout)
        settings.update { it.copy(watched = setOf(cemu)) }
        put("${data(cemu)}/mlc01/usr/save/00050000/10172600/user/80000001/save.dat")
        assertIs<SyncResult.Ran>(sync(definitions, forPackage = cemu))
        assertEquals(
            GameIdentity("wiiu", "10172600", "00050000/10172600", "0005000010172600", 0),
            requests.single().game,
        )
    }

    @Test
    fun twoFilesOfOneNameAreNotGuessedAt() {
        switchGame("Mario Kart 8 Deluxe.xci", "")
        switchGame("Mario Kart 8 Deluxe [US].xci", "")
        roms += rom(9, "Mario Kart 8 Deluxe.nsp", "switch", titleId = ZELDA)
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(emptyList(), requests)
        // The list names the files, so the save isn't also one without a file.
        assertEquals(
            listOf("Mario Kart 8 Deluxe [US].xci", "Mario Kart 8 Deluxe.xci"),
            records
                .read()
                .leftOut
                .map { (key, why) ->
                    File(key.path).name.also { assertEquals(LeftOut.NO_ID, why) }
                }.sorted(),
        )
        assertEquals(emptyMap(), records.read().withoutFile)
    }

    /** A file that can't be read is no reason to keep quiet about a save of another game. */
    @Test
    fun anotherGamesUnreadableFileDoesNotHideAMissingOne() {
        switchGame("Resident Evil.xci", "")
        roms += rom(8, "Resident Evil", "switch")
        roms += rom(9, "Zelda.nsp", "switch", titleId = ZELDA)
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(mapOf(peanuts to listOf("Zelda.nsp")), records.read().withoutFile)
    }

    /** RomM and sigil call these Switch games, but Peanuts Native doesn't play them. */
    @Test
    fun aSwitch2GameIsNotOneOfASwitchEmulators() {
        val ocarina = "0400486024DEC000"
        switchGame("Ocarina.nup", ocarina)
        switchGame("Zelda.nsp", ZELDA)
        roms += rom(20, "Ocarina.nup", "switch", ocarina)
        remoteSaves = listOf(inRomm(20))
        put("$peanutsSaves/$ocarina/save.dat")
        put("$peanutsSaves/$ZELDA/save.dat")
        prefs(peanuts, text("folder_save_$ocarina", "$SHARED/Saves"), "launcher")
        put("$SHARED/Saves/0100152000022000/save.dat")
        assertNull(syncPeanuts().fallback)
        assertEquals(setOf("Zelda.nsp"), found().keys)
        assertNull(records.read().withoutFile[peanuts])
        settings.update { it.copy(watched = setOf("dev.asterwake.android")) }
        put("$SHARED/Android/data/dev.asterwake.android/files/saves/$ocarina/save.dat")
        sync(definitions, forPackage = "dev.asterwake.android")
        assertEquals(setOf("dev.asterwake.android"), found().getValue("Ocarina.nup").savedIn)
    }

    @Test
    fun aSwitch2GameIsKnownByItsNameToo() {
        switchGame("Ocarina [0400486024DEC000].nup", "")
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        assertEquals(emptySet(), found().keys)
    }

    @Test
    fun whatAnOlderVersionNotedOfASwitch2GameGoes() {
        val ocarina = "0400486024DEC000"
        switchGame("Ocarina.nup", ocarina)
        switchGame("Zelda.nsp", ZELDA)
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        val path = File(games, "Ocarina.nup").path
        val key = GameKey(peanuts, path)
        val other = GameKey("dev.asterwake.android", path)
        val before = records.read()
        records.update {
            it.copy(
                games = it.games + listOf(key, other).associateWith { GameRecord(20) },
                leftOut = mapOf(key to LeftOut.SHARED_FOLDER),
                conflicts = mapOf(ConflictKey(key) to Conflict(path, 20, peanuts)),
            )
        }
        syncPeanuts()
        assertEquals(before.games.keys + other, records.read().games.keys)
        assertEquals(emptyMap(), records.read().leftOut)
        assertEquals(emptyMap(), records.read().conflicts)
    }

    @Test
    fun theEmulatorsOwnKeyHasAGameWithoutAnIdReadOnceMore() {
        switchGame("mystery.nsp", "")
        put("$peanutsSaves/$ZELDA/save.dat")
        syncPeanuts()
        val before = identified
        assertTrue(before > 0)
        syncPeanuts()
        assertEquals(before, identified)
        put("/data/data/$peanuts/files/keys/prod.keys", "header_key = ${"0f".repeat(32)}")
        switchGame("mystery.nsp", ZELDA)
        roms += rom(9, "mystery.nsp", "switch", titleId = ZELDA)
        syncPeanuts()
        assertEquals(ZELDA, found().getValue("mystery.nsp").titleId)
        val after = identified
        syncPeanuts()
        assertEquals(after, identified)
        assertTrue("0f0f" !in File(dir, "library.json").takeIf { it.exists() }?.readText().orEmpty())
    }
}

private const val ZELDA = "0100F2C0115B6000"
