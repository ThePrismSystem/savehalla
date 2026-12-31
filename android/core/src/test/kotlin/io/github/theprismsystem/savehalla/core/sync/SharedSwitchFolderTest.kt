package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.status.StatusRows
import io.github.theprismsystem.savehalla.core.status.SyncActivity
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** A game whose picked save folder is one that other games save in too. */
class SharedSwitchFolderTest : ShippedSyncFixture() {
    private fun switchGame(
        file: String,
        id: String,
        romId: Int,
    ) = game(file, GameIdentity("switch", id, id, id, 0), id = romId)

    private fun picks(vararg folders: Pair<String, String>) =
        prefs(ASTERWAKE, folders.joinToString("") { (id, folder) -> text("folder_save_$id", folder) }, "launcher")

    private fun note(result: SyncResult) = assertIs<SyncResult.Ran>(result).fallback

    init {
        switchGame("Ocarina.nsp", OCARINA, 20)
        switchGame("Kirby.nsp", KIRBY, 21)
        put("${data(ASTERWAKE)}/saves/$KIRBY/file0")
    }

    @Test
    fun aFolderThatHoldsOtherGamesSavesIsLeftAlone() {
        picks(OCARINA to CARD)
        put("$CARD/$OTHER/save.dat")
        val note = assertNotNull(note(run(ASTERWAKE)))
        assertEquals(listOf(KIRBY), requests.map { it.game.titleId })
        assertContains(note, "Ocarina")
        assertContains(note, CARD)
    }

    @Test
    fun nothingComesDownIntoSuchAFolder() {
        picks(OCARINA to CARD)
        put("$CARD/$OTHER/save.dat")
        settings.update { it.copy(watched = setOf(ASTERWAKE), mode = SyncMode.TWO_WAY) }
        remoteSaves = listOf(RommSave(5, "s", "autosave", "2026-12-23T10:00:00", "h", 20, "peanuts", "dev-2"))
        sync(definitions, forPackage = ASTERWAKE, twoWay = twoWay())
        assertEquals(emptyList(), restored)
        assertEquals(emptyMap(), records.read().conflicts)
        assertEquals("save", File(at("$CARD/$OTHER/save.dat")).readText())
    }

    @Test
    fun aLaunchOfSuchAGameIsNotHeld() {
        picks(OCARINA to CARD)
        put("$CARD/$OTHER/save.dat")
        settings.update { it.copy(watched = setOf(ASTERWAKE)) }
        sync(definitions, forPackage = ASTERWAKE)
        val glances = runBlocking { glanceSync(definitions).glance(ASTERWAKE, access) }
        assertEquals(
            listOf(KIRBY),
            glances.seen.flatMap { it.targets }.map { it.game.titleId },
        )
        assertContains(assertNotNull(glances.problem), CARD)
    }

    @Test
    fun twoGamesWithOneFolderAreBothLeftAlone() {
        picks(OCARINA to CARD, KIRBY to CARD)
        put("$CARD/save.dat")
        val note = assertNotNull(note(run(ASTERWAKE)))
        assertEquals(emptyList(), requests)
        assertContains(note, "Ocarina")
        assertContains(note, "Kirby")
    }

    @Test
    fun aFolderAboveAnotherGamesIsLeftAloneButThatGameIsNot() {
        picks(OCARINA to CARD, KIRBY to "$CARD/kirby")
        put("$CARD/kirby/file0")
        assertNotNull(note(run(ASTERWAKE)))
        assertEquals(listOf(KIRBY), requests.map { it.game.titleId })
    }

    @Test
    fun aFolderOfItsOwnIsBackedUp() {
        picks(OCARINA to "$CARD/ocarina")
        put("$CARD/ocarina/save.dat")
        put("$CARD/$OTHER/save.dat")
        assertNull(note(run(ASTERWAKE)))
        assertEquals(setOf(OCARINA, KIRBY), requests.map { it.game.titleId }.toSet())
    }

    @Test
    fun aSaveInsideAnotherGamesFolderIsNotTheGames() {
        switchGame("Chronicles.nsp", OTHER, 22)
        picks(OCARINA to CARD)
        put("$CARD/$OTHER/save.dat")
        run(ASTERWAKE)
        assertEquals(listOf(KIRBY), requests.map { it.game.titleId })
    }

    @Test
    fun aFolderThatHoldsAnotherEmulatorsSavesIsLeftAlone() {
        records.update { it.copy(saveRoots = mapOf("org.snes" to "$CARD/snes")) }
        picks(OCARINA to CARD)
        put("$CARD/snes/Zelda.bin")
        assertContains(assertNotNull(note(run(ASTERWAKE))), CARD)
        assertEquals(listOf(KIRBY), requests.map { it.game.titleId })
    }

    /** RetroArch's root is its own folder, whatever folder its settings name for the saves. */
    @Test
    fun aFolderRetroArchSavesInIsLeftAlone() {
        val ra = "com.retroarch.aarch64"
        val home = data(ra)
        game("a.z64", GameIdentity("n64", "NZLE", "NZLE", "NZLE", 0), id = 23)
        put("$home/retroarch.cfg", "savefile_directory = \"$CARD\"\n")
        put("/data/data/$ra/info/mupen_libretro.info", "corename = \"Mupen\"\n")
        val item = "{\"path\":\"${games.path}/a.z64\",\"core_path\":\"/cores/mupen_libretro_android.so\"}"
        put("/data/data/$ra/content_history.lpl", "{\"items\":[$item]}")
        put("$CARD/Mupen/a.srm")
        run(ra)
        val real =
            records
                .read()
                .games
                .filterKeys { it.pkg == ra }
                .values
                .single()
                .saveFolders
        assertEquals(setOf("$CARD/Mupen"), real)
        // Only the folder tells, as this file could be a Switch game's.
        File(at("$CARD/Mupen/a.srm")).delete()
        put("$CARD/Mupen/a.bin")
        picks(OCARINA to CARD)
        assertNotNull(note(run(ASTERWAKE)))
        assertEquals(listOf(KIRBY), requests.map { it.game.titleId })
    }

    @Test
    fun aFolderWithSavesOfAnEmulatorNeverSyncedIsLeftAlone() {
        picks(OCARINA to CARD)
        put("$CARD/snes/Zelda.srm")
        assertNotNull(note(run(ASTERWAKE)))
        assertEquals(listOf(KIRBY), requests.map { it.game.titleId })
    }

    @Test
    fun aFolderAboveTheGameFilesIsLeftAlone() {
        settings.update { it.copy(gameFolders = it.gameFolders + "$CARD/roms") }
        picks(OCARINA to CARD)
        put("$CARD/roms/readme.txt")
        assertNotNull(note(run(ASTERWAKE)))
        assertEquals(listOf(KIRBY), requests.map { it.game.titleId })
    }

    /** Kirby's folder is its usual one, which no setting names. */
    @Test
    fun aGameSetToAnotherGamesUsualFolderIsLeftAloneWithIt() {
        picks(OCARINA to "${data(ASTERWAKE)}/saves/$KIRBY")
        assertNotNull(note(run(ASTERWAKE)))
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aFolderNamedForAnotherGameIsLeftAlone() {
        picks(OCARINA to "$CARD/$OTHER")
        put("$CARD/$OTHER/save.dat")
        assertNotNull(note(run(ASTERWAKE)))
        assertEquals(listOf(KIRBY), requests.map { it.game.titleId })
    }

    @Test
    fun sixteenDigitsThatNameNoGameAreTheGamesOwn() {
        picks(OCARINA to "$CARD/ocarina")
        put("$CARD/ocarina/0100F3400332C000.sav")
        put("$CARD/ocarina/0000000000000001/slot.dat")
        assertNull(note(run(ASTERWAKE)))
        assertEquals(setOf(OCARINA, KIRBY), requests.map { it.game.titleId }.toSet())
    }

    /** It isn't tried again, so an old error would stay for good. */
    @Test
    fun aGameLeftAloneSaysWhyInPlaceOfAnOldError() {
        picks(OCARINA to CARD)
        put("$CARD/$OTHER/save.dat")
        run(ASTERWAKE)
        val path =
            library
                .read()
                .games
                .single { it.titleId == OCARINA }
                .path
        val key = GameKey(ASTERWAKE, path)
        records.update { it.copy(games = mapOf(key to GameRecord(20, errors = GameErrors(save = "Too large")))) }
        run(ASTERWAKE)
        val now = records.read()
        assertEquals(GameErrors(), now.games.getValue(key).errors)
        assertEquals(LeftOut.SHARED_FOLDER, now.leftOut[key])
        val (_, rows) = StatusRows.from(now, emptyMap(), SyncActivity(emptySet(), emptyMap(), null), emptyMap()) { it }
        assertEquals(emptyList(), rows.filter { it.path == path })
    }

    private companion object {
        const val ASTERWAKE = "dev.asterwake.android"
        const val OCARINA = "0400486024DEC000"
        const val KIRBY = "01004D300C5AE000"
        const val OTHER = "010074F013262000"
        const val CARD = "/storage/6B10-F074/saves/switch"
    }
}
