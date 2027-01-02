package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlin.test.Test
import kotlin.test.assertEquals

class IniFileTest {
    @Test
    fun readsSectionsAndKeys() {
        assertEquals(mapOf("Core" to mapOf("SlotA" to "8")), IniFile.parse("[Core]\nSlotA = 8\n"))
    }

    @Test
    fun skipsComments() {
        val parsed = IniFile.parse("; top\n[Core]\n# note\nSlotA=1\n  ; indented\n")
        assertEquals(mapOf("Core" to mapOf("SlotA" to "1")), parsed)
    }

    @Test
    fun keepsQtKeys() {
        val parsed = IniFile.parse("[UI]\nPaths\\gamedirs\\1\\path=x\n")
        assertEquals("x", parsed.getValue("UI")["Paths\\gamedirs\\1\\path"])
    }

    @Test
    fun lastValueWins() {
        assertEquals("2", IniFile.parse("[A]\nk=1\nk=2\n").getValue("A").getValue("k"))
    }

    @Test
    fun keysBeforeAnySectionGoInTheEmptySection() {
        assertEquals(mapOf("" to mapOf("k" to "v")), IniFile.parse("k = v"))
    }

    @Test
    fun linesWithoutEqualsAreIgnored() {
        assertEquals(emptyMap(), IniFile.parse("[A]\njunk\n"))
    }

    @Test
    fun namesMatchInAnyCaseAndQuotesAreDropped() {
        val ini = IniFile.parse("[core]\nslota = 1\n[Core]\nMemcardAPath = \"/cards/a.raw\"\n")
        assertEquals("1", ini["Core"]?.get("SlotA"))
        assertEquals("/cards/a.raw", ini["CORE"]?.get("memcardapath"))
    }

    private fun game(
        id: String,
        maker: String? = null,
    ) = GameIdentity("gamecube", id, id, id, 0, maker = maker)

    /** A mod can have the ID of its game with a maker of its own. */
    @Test
    fun settingsFilesOfAnotherMakerAreNotTheGames() {
        val names = listOf("G.ini", "GZL.ini", "GZLE01.ini", "GZLEX1.ini")
        assertEquals(names - "GZLEX1.ini", names.filter { isDolphinSettingsOf(it, game("GZLE", "01")) })
        assertEquals(names, names.filter { isDolphinSettingsOf(it, game("GZLE")) })
    }

    @Test
    fun aByteOrderMarkIsNotPartOfTheFirstLine() {
        assertEquals(mapOf("General" to mapOf("a" to "1")), IniFile.parse("\uFEFF[General]\na = 1\n"))
    }

    @Test
    fun settingsFilesOfAGameGoByTheStartOfItsId() {
        val names = listOf("G.ini", "GZL.ini", "GZLE01.ini", "GZLE01r1.ini", "GZLP01.ini", "GAL.ini")
        assertEquals(names.take(3), names.filter { isDolphinSettingsOf(it, game("GZLE")) })
        assertEquals(emptyList(), names.filter { isDolphinSettingsOf(it, game("")) })
    }

    @Test
    fun entriesKeepRepeatsAndSkipComments() {
        val entries = IniFile.entries("a = 1\n[S]\n; a = 2\n# a = 3\na = 4\na = \"5\"\n")
        assertEquals(listOf(null, "S", "S"), entries.map { it.section })
        assertEquals(listOf("1", "4", "\"5\""), entries.map { it.value })
        assertEquals("5", IniFile.parse("[S]\na = 4\na = \"5\"\n")["s"]?.get("A"))
    }
}
