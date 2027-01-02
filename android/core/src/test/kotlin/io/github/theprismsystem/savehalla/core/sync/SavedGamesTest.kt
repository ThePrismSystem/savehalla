package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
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

    /** In two-way sync, the games that only RomM has a save of count too. */
    private fun syncDolphin(mode: SyncMode = SyncMode.TWO_WAY): SyncResult.Ran {
        put("$dolphinHome/Config/Dolphin.ini", "[Core]\nSlotA = 8\n")
        settings.update { it.copy(watched = setOf(dolphinPkg), mode = mode) }
        return assertIs<SyncResult.Ran>(sync(definitions, forPackage = dolphinPkg, twoWay = twoWay()))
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

    /** The player made space after the save went to RomM. */
    @Test
    fun aSyncedSaveWhoseGameFileWasDeletedIsNotCalledMissing() {
        disc("Game 1.iso", "GX01")
        val quest = disc("Quest.iso", "GX77")
        roms += rom(9, "Quest (USA).iso", "ngc", titleId = "GX77")
        gci("GX77")
        syncDolphin()
        records.update {
            it.copy(games = mapOf(GameKey(dolphinPkg, quest.path) to GameRecord(9, pkg = dolphinPkg, uploadedAtMs = 5)))
        }
        quest.delete()
        now += DAY
        syncDolphin()
        assertEquals(emptyMap(), records.read().withoutFile)
    }

    @Test
    fun aSaveWhoseGameFileWasDeletedBeforeItSyncedIsNamed() {
        disc("Game 1.iso", "GX01")
        val quest = disc("Quest.iso", "GX77")
        roms += rom(9, "Quest (USA).iso", "ngc", titleId = "GX77")
        gci("GX77")
        syncDolphin()
        assertEquals(emptyMap(), records.read().withoutFile)
        // Another emulator's copy is in RomM, this one's never went there,
        val key = GameKey(dolphinPkg, quest.path)
        // and only a save state of this one did.
        val synced = GameRecord(9, uploadedAtMs = 5)
        val stateOnly = GameRecord(9, states = mapOf("StateSaves/GX77.s01" to StateRecord(1, "ab")), pulledAtMs = 5)
        records.update { it.copy(games = mapOf(key to stateOnly, key.copy(pkg = "org.other") to synced)) }
        quest.delete()
        now += DAY
        syncDolphin()
        assertEquals(mapOf(dolphinPkg to listOf("Quest")), records.read().withoutFile)
    }

    /** A game with only save states has no save that could be missing in RomM. */
    @Test
    fun aGameWithOnlySyncedStatesIsNotCalledMissing() {
        disc("Game 1.iso", "GX01")
        val quest = disc("Quest.iso", "GX7701")
        roms += rom(9, "Quest (USA).iso", "ngc", titleId = "GX7701")
        put("$dolphinHome/StateSaves/GX7701.s01", "state")
        syncDolphin()
        val key = GameKey(dolphinPkg, quest.path)
        val synced = GameRecord(9, states = mapOf("StateSaves/GX7701.s01" to StateRecord(1, "ab")))
        records.update { it.copy(games = mapOf(key to synced)) }
        quest.delete()
        now += DAY
        syncDolphin()
        assertEquals(emptyMap(), records.read().withoutFile)
        // Nor is it a save of a game that RomM lacks.
        assertEquals(emptyMap(), records.read().savesWithoutGame)
        // A state that never went to RomM is missing there.
        put("$dolphinHome/StateSaves/GX7701.s02", "state")
        now += DAY
        syncDolphin()
        assertEquals(mapOf(dolphinPkg to listOf("Quest")), records.read().withoutFile)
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
        prefs(azahar, text(checkNotNull(source.setting.key), link))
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

    /** The player can put such a save on the device from the Status screen. */
    @Test
    fun backUpOnlyFindsAGameThatOnlyRommHasASaveOfByItsTitle() {
        disc("Game 1.iso", "GX01")
        disc("Renamed.iso", "GX02")
        roms += rom(9, "Game 1.iso", "ngc", titleId = "GX01")
        roms += rom(8, "Game 2.iso", "ngc", titleId = "GX02")
        remoteSaves = listOf(inRomm(9), inRomm(8))
        syncDolphin(SyncMode.BACKUP_ONLY)
        assertEquals(setOf("Game 1.iso"), opened.toSet())
        assertEquals(setOf("Game 1.iso"), found().keys)
        syncDolphin(SyncMode.TWO_WAY)
        assertEquals(setOf("Game 1.iso", "Renamed.iso"), found().keys)
        // What was read then still counts.
        syncDolphin(SyncMode.BACKUP_ONLY)
        assertEquals(setOf("Game 1.iso", "Renamed.iso"), found().keys)
    }

    @Test
    fun aSyncTellsWhatItIsDoing() {
        disc("Game 1.iso", "GX01")
        disc("Game 2.iso", "GX02")
        roms += rom(9, "Quest.iso", "ngc", titleId = "GX02")
        roms += rom(8, "Game 1.iso", "ngc", titleId = "GX01")
        remoteSaves = listOf(inRomm(9))
        gci("GX01")
        syncDolphin()
        assertEquals(listOf(SyncStep.Finding(0, 2), SyncStep.InRomm(0, 1), SyncStep.Sending(0, 1)), steps.distinct())
    }

    @Test
    fun aFileReadForItsHashesIsNamed() {
        val twin = disc("Twin.iso", "GX01")
        roms += listOf(rom(8, "A.iso", "ngc", "GX01"), rom(9, "B.iso", "ngc", "GX01"))
        gci("GX01")
        settings.update { it.copy(watched = setOf(dolphinPkg)) }
        put("$dolphinHome/Config/Dolphin.ini", "[Core]\nSlotA = 8\n")
        sync(definitions, hashLimit = 1, forPackage = dolphinPkg)
        assertTrue(SyncStep.Reading(twin.name) in steps)
    }

    @Test
    fun aSaveOnlyRommHasIsToldFromOneThatIsHere() {
        disc("Game 1.iso", "GX01")
        disc("Game 2.iso", "GX02")
        roms += rom(9, "Game 1.iso", "ngc", titleId = "GX01")
        roms += rom(8, "Game 2.iso", "ngc", titleId = "GX02")
        remoteSaves = listOf(inRomm(9), inRomm(8))
        gci("GX02")
        syncDolphin(SyncMode.BACKUP_ONLY)
        assertEquals(setOf(dolphinPkg), listed("Game 1.iso").onlyInRomm)
        assertEquals(emptySet(), listed("Game 2.iso").onlyInRomm)
        gci("GX01")
        syncDolphin(SyncMode.BACKUP_ONLY)
        assertEquals(emptySet(), listed("Game 1.iso").onlyInRomm)
    }

    /** The profile's own folder has a file of achievements for each game played. */
    @Test
    fun anXboxProfileHoldsNoSaves() {
        val xendroid = "xendroid.compose"
        val content = "$SHARED/Android/data/$xendroid/files/compose/content/E03000003B7328F0"
        File(games, "Halo.iso").writeText("disc")
        identities["Halo.iso"] = GameIdentity("xbox360", "4D5307E6", "4D5307E6", "4D5307E6", 0)
        roms += rom(9, "Halo.iso", "xbox360", titleId = "4D5307E6")
        settings.update { it.copy(watched = setOf(xendroid)) }
        put("$content/FFFE07D1/00010000/E03000003B7328F0/4D5307E6.gpd")
        sync(definitions, forPackage = xendroid)
        assertEquals(emptySet(), found().keys)
        put("$content/4D5307E6/00000001/save")
        sync(definitions, forPackage = xendroid)
        assertEquals(setOf("Halo.iso"), found().keys)
    }

    /** RomM doesn't know the game either, so only its ID tells of the save. */
    @Test
    fun aSaveOfAGameThatNobodyKnowsIsNoted() {
        disc("Game 1.iso", "GX01")
        gci("GX01")
        gci("ZZ99")
        syncDolphin()
        assertEquals(mapOf(dolphinPkg to listOf("ZZ99")), records.read().savesWithoutGame)
        assertEquals(emptyMap(), records.read().withoutFile)
        roms += rom(9, "Quest (USA).iso", "ngc", titleId = "ZZ99")
        now += DAY
        syncDolphin()
        assertEquals(emptyMap(), records.read().savesWithoutGame)
    }
}

private const val MINUTE = 60_000L
