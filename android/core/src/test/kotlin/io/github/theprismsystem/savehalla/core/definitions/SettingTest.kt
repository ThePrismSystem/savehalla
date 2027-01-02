package io.github.theprismsystem.savehalla.core.definitions

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SettingTest {
    private val dolphin =
        Setting("{root}/Config/Dolphin.ini", SettingFormat.INI, section = "General", keyPattern = """ISOPath\d+""")

    @Test
    fun readsEveryMatchingKeyInTheSection() {
        val ini =
            """
            [General]
            ISOPaths = 2
            ISOPath0 = /storage/emulated/0/Games/GC
            ISOPath1 = content://com.android.externalstorage.documents/tree/primary%3AGames%2FWii
            [Core]
            ISOPath2 = /not/this/one
            """.trimIndent()
        assertEquals(listOf("/storage/emulated/0/Games/GC", "/storage/emulated/0/Games/Wii"), dolphin.folders(ini))
    }

    @Test
    fun repeatedKeysAllCount() {
        val source =
            Setting("{root}/settings.ini", SettingFormat.INI, section = "GameList", keyPattern = "RecursivePaths")
        val ini = "[GameList]\nRecursivePaths = /a\nRecursivePaths = /b\n"
        assertEquals(listOf("/a", "/b"), source.folders(ini))
    }

    @Test
    fun keysWithBackslashesMatch() {
        val source =
            Setting(
                "{root}/config/config.ini",
                SettingFormat.INI,
                section = "UI",
                keyPattern = """Paths\\gamedirs\\\d+\\path""",
            )
        val ini = "[UI]\nPaths\\gamedirs\\size=1\nPaths\\gamedirs\\1\\path=/storage/emulated/0/Switch\n"
        assertEquals(listOf("/storage/emulated/0/Switch"), source.folders(ini))
    }

    @Test
    fun readsAPreference() {
        val source =
            Setting("{app_data}/shared_prefs/{package}_preferences.xml", SettingFormat.PREFS, key = "game_path")
        val link = "content://com.android.externalstorage.documents/tree/1234-ABCD%3A3DS"
        val xml = "<map><string name=\"game_path\">$link</string></map>"
        assertEquals(listOf("/storage/1234-ABCD/3DS"), source.folders(xml))
    }

    @Test
    fun readsAJsonListInAPreference() {
        val source =
            Setting("{app_data}/shared_prefs/{package}_preferences.xml", SettingFormat.PREFS_LIST, key = "game_paths")
        val links =
            "[&quot;content://com.android.externalstorage.documents/tree/primary%3AGames%2F3DS&quot;," +
                "&quot;/storage/1234-ABCD/3DS&quot;]"
        val xml = "<map><string name=\"game_paths\">$links</string></map>"
        assertEquals(listOf("/storage/emulated/0/Games/3DS", "/storage/1234-ABCD/3DS"), source.folders(xml))
    }

    @Test
    fun aJsonListThatIsNotAListThrows() {
        val source =
            Setting("{app_data}/shared_prefs/p.xml", SettingFormat.PREFS_LIST, key = "game_paths")
        assertFailsWith<IOException> { source.folders("<map><string name=\"game_paths\">[not json</string></map>") }
        assertFailsWith<IOException> { source.folders("<map><string name=\"game_paths\">{\"a\": 1}</string></map>") }
        assertEquals(emptyList(), source.folders("<map></map>"))
        assertEquals(emptyList(), source.folders("<map><string name=\"game_paths\"></string></map>"))
    }

    @Test
    fun anEmptySettingIsAValueAndNoFolder() {
        val card = Setting("{root}/a.ini", SettingFormat.INI, section = "MemoryCards", key = "Slot1_Filename")
        val ini = "[MemoryCards]\nSlot1_Filename =\n"
        assertEquals("", card.value(ini))
        assertNull(SaveRootSource(card).read(ini))
        assertEquals(emptyList(), card.folders(ini))
    }

    @Test
    fun readsRecursivePathsSplitOnSemicolons() {
        val source =
            Setting("{root}/settings.ini", SettingFormat.INI, section = "GameList", keyPattern = "RecursivePaths|Paths")
        val ini = "[GameList]\nRecursivePaths = /a;/b\nPaths = /c\n"
        assertEquals(listOf("/a", "/b", "/c"), source.folders(ini))
    }

    @Test
    fun readsCemuGamePaths() {
        val source = Setting("{root}/settings.xml", SettingFormat.XML, element = "GamePaths/Entry")
        val xml =
            "<content><GamePaths><Entry>/storage/emulated/0/WiiU</Entry><Entry>/x</Entry></GamePaths>" +
                "<Other><Entry>/no</Entry></Other></content>"
        assertEquals(listOf("/storage/emulated/0/WiiU", "/x"), source.folders(xml))
    }

    @Test
    fun brokenXmlThrows() {
        val source = Setting("{root}/settings.xml", SettingFormat.XML, element = "GamePaths/Entry")
        assertFailsWith<IOException> { source.folders("<content><GamePaths>") }
        assertEquals(emptyList(), source.folders(""))
    }

    @Test
    fun linkToAnotherProviderIsDropped() {
        assertEquals(emptyList(), dolphin.folders("[General]\nISOPath0 = content://com.example.cloud/tree/x\n"))
    }

    @Test
    fun missingSectionGivesNothing() {
        assertEquals(emptyList(), dolphin.folders("[Core]\nSlotA = 8\n"))
    }

    @Test
    fun emptyValuesAreSkipped() {
        assertEquals(emptyList(), dolphin.folders("[General]\nISOPath0 =\n"))
    }

    @Test
    fun aSettingMissingWhatItsFormatNeedsIsRefused() {
        listOf(
            { Setting("a.ini", SettingFormat.INI) },
            { Setting("a.ini", SettingFormat.INI, key = "a", keyPattern = "a") },
            { Setting("a.yml", SettingFormat.YAML) },
            { Setting("a.xml", SettingFormat.XML) },
            { Setting("a.xml", SettingFormat.PREFS) },
            { Setting("a.xml", SettingFormat.PREFS_LIST) },
            { Setting("a.xml", SettingFormat.PREFS_OBJECT, key = "a") },
            { Setting("a.xml", SettingFormat.PREFS_OBJECT, section = "a") },
        ).forEach { assertFailsWith<IllegalArgumentException> { it() } }
    }

    @Test
    fun aRepeatedKeyTakesTheLastOne() {
        val setting = Setting("a.ini", SettingFormat.INI, key = "Path", section = "Folders")
        assertEquals("/b", setting.value("[Folders]\nPath = /a\npath = \"/b\"\n"))
        assertEquals("", setting.value("[Folders]\nPath = /a\nPath =\n"))
    }

    @Test
    fun aPreferenceOfAnyTypeIsRead() {
        val setting = Setting("p.xml", SettingFormat.PREFS, key = "Card1Type", section = "MemoryCards")
        val card = { element: String -> setting.value("<map>$element</map>") }
        assertEquals("Shared", card("<string name=\"MemoryCards/Card1Type\">Shared</string>"))
        assertEquals("2", card("<int name=\"MemoryCards/Card1Type\" value=\"2\" />"))
        assertNull(card("<string name=\"Card1Type\">Shared</string>"))
    }

    @Test
    fun aFieldOfAPreferenceIsRead() {
        val setting = Setting("p.xml", SettingFormat.PREFS_OBJECT, key = "card", section = "config")
        val field = { json: String -> setting.value("<map><string name=\"config\">$json</string></map>") }
        assertEquals("a.ps2", field("""{"card":"a.ps2"}"""))
        listOf("""{"other":1}""", """{"card":{}}""", "[]").forEach { assertNull(field(it)) }
        // Taken for none, a card that the player chose would be another one.
        assertFailsWith<IOException> { field("""{"card":"a""") }
        assertNull(setting.value("<map/>"))
    }

    @Test
    fun aHalfOpenSectionHeaderIsAKeyLineElsewhere() =
        assertEquals(
            emptyList(),
            dolphin.folders("[General\nISOPath0 = /storage/emulated/0/Games\n"),
        )

    @Test
    fun aQuotedLinkIsRead() {
        val source = Setting("x", SettingFormat.INI, section = "UI", keyPattern = """Paths\\gamedirs\\\d+\\path""")
        val link = "content://com.android.externalstorage.documents/tree/1234-ABCD%3ARoms%2FSwitch"
        assertEquals(
            listOf("/storage/1234-ABCD/Roms/Switch"),
            source.folders("[UI]\nPaths\\gamedirs\\1\\path=\"$link\"\n"),
        )
    }

    @Test
    fun aStringSetHoldsSeveralFolders() {
        val source = Setting("{app_data}/p.xml", SettingFormat.PREFS, key = "GameList/Paths")
        val text = "<map><set name=\"GameList/Paths\"><string>/a</string><string>/b</string></set></map>"
        assertEquals(listOf("/a", "/b"), source.folders(text))
        assertEquals(emptyList(), source.folders("<map></map>"))
    }
}
