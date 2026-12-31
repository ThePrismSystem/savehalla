package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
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

    private companion object {
        const val ASTERWAKE = "dev.asterwake.android"
        const val OCARINA = "0400486024DEC000"
        const val KIRBY = "01004D300C5AE000"
        const val OTHER = "010074F013262000"
        const val CARD = "/storage/6B10-F074/saves/switch"
    }
}
