package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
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
}
