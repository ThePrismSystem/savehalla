package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlin.test.Test
import kotlin.test.assertEquals

class FlycastSettingsTest {
    private val flycast = DefinitionLoader.loadAll().single { it.id == "flycast" }
    private val settings = requireNotNull(javaClass.getResource("/fixtures/flycast/emu.cfg")).readText()

    private fun ownOptions(serial: String): Map<String, String> {
        val games = IniFile.gameSections(settings).mapKeys { "${it.key}.ini" }
        return flycast.gameOptions(games, GameIdentity("dreamcast", serial, serial, serial, 0))
    }

    @Test
    fun aGameHasItsOwnValueOrThatOfAllGames() {
        assertEquals(mapOf("PerGameVmu" to "yes"), flycast.readOptions { settings })
        assertEquals(mapOf("PerGameVmu" to "no"), ownOptions("MK-51000"))
        assertEquals(emptyMap(), ownOptions("T1401D  50"))
        assertEquals(emptyMap(), ownOptions("T40509D"))
    }

    @Test
    fun linesOutsideASectionBelongToNoGame() {
        assertEquals(emptyMap(), IniFile.gameSections("config.PerGameVmu = no\n[A]\nPerGameVmu = no\n"))
    }
}
