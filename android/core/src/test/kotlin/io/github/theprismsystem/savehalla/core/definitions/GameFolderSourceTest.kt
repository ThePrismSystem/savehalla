package io.github.theprismsystem.savehalla.core.definitions

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GameFolderSourceTest {
    private val dolphin = GameFolderSource("{root}/Config/Dolphin.ini", SourceFormat.INI, "General", """ISOPath\d+""")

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
        assertEquals(listOf("/storage/emulated/0/Games/GC", "/storage/emulated/0/Games/Wii"), dolphin.read(ini))
    }

    @Test
    fun repeatedKeysAllCount() {
        val source = GameFolderSource("{root}/settings.ini", SourceFormat.INI, "GameList", "RecursivePaths")
        val ini = "[GameList]\nRecursivePaths = /a\nRecursivePaths = /b\n"
        assertEquals(listOf("/a", "/b"), source.read(ini))
    }

    @Test
    fun keysWithBackslashesMatch() {
        val source =
            GameFolderSource("{root}/config/config.ini", SourceFormat.INI, "UI", """Paths\\gamedirs\\\d+\\path""")
        val ini = "[UI]\nPaths\\gamedirs\\size=1\nPaths\\gamedirs\\1\\path=/storage/emulated/0/Switch\n"
        assertEquals(listOf("/storage/emulated/0/Switch"), source.read(ini))
    }

    @Test
    fun readsAPreference() {
        val source =
            GameFolderSource(
                "{app_data}/shared_prefs/{package}_preferences.xml",
                SourceFormat.PREFS_XML,
                key = "game_path",
            )
        val link = "content://com.android.externalstorage.documents/tree/1234-ABCD%3A3DS"
        val xml = "<map><string name=\"game_path\">$link</string></map>"
        assertEquals(listOf("/storage/1234-ABCD/3DS"), source.read(xml))
    }

    @Test
    fun readsAJsonListInAPreference() {
        val source =
            GameFolderSource(
                "{app_data}/shared_prefs/{package}_preferences.xml",
                SourceFormat.PREFS_JSON_LIST,
                key = "game_paths",
            )
        val links =
            "[&quot;content://com.android.externalstorage.documents/tree/primary%3AGames%2F3DS&quot;," +
                "&quot;/storage/1234-ABCD/3DS&quot;]"
        val xml = "<map><string name=\"game_paths\">$links</string></map>"
        assertEquals(listOf("/storage/emulated/0/Games/3DS", "/storage/1234-ABCD/3DS"), source.read(xml))
    }

    @Test
    fun aJsonListThatIsNotAListThrows() {
        val source =
            GameFolderSource("{app_data}/shared_prefs/p.xml", SourceFormat.PREFS_JSON_LIST, key = "game_paths")
        assertFailsWith<IOException> { source.read("<map><string name=\"game_paths\">[not json</string></map>") }
        assertFailsWith<IOException> { source.read("<map><string name=\"game_paths\">{\"a\": 1}</string></map>") }
        assertEquals(emptyList(), source.read("<map></map>"))
    }

    @Test
    fun readsRecursivePathsSplitOnSemicolons() {
        val source = GameFolderSource("{root}/settings.ini", SourceFormat.INI, "GameList", "RecursivePaths|Paths")
        val ini = "[GameList]\nRecursivePaths = /a;/b\nPaths = /c\n"
        assertEquals(listOf("/a", "/b", "/c"), source.read(ini))
    }

    @Test
    fun readsCemuGamePaths() {
        val source = GameFolderSource("{root}/settings.xml", SourceFormat.XML_LIST, element = "GamePaths/Entry")
        val xml =
            "<content><GamePaths><Entry>/storage/emulated/0/WiiU</Entry><Entry>/x</Entry></GamePaths>" +
                "<Other><Entry>/no</Entry></Other></content>"
        assertEquals(listOf("/storage/emulated/0/WiiU", "/x"), source.read(xml))
    }

    @Test
    fun brokenXmlThrows() {
        val source = GameFolderSource("{root}/settings.xml", SourceFormat.XML_LIST, element = "GamePaths/Entry")
        assertFailsWith<IOException> { source.read("<content><GamePaths>") }
        assertEquals(emptyList(), source.read(""))
    }

    @Test
    fun linkToAnotherProviderIsDropped() {
        assertEquals(emptyList(), dolphin.read("[General]\nISOPath0 = content://com.example.cloud/tree/x\n"))
    }

    @Test
    fun missingSectionGivesNothing() {
        assertEquals(emptyList(), dolphin.read("[Core]\nSlotA = 8\n"))
    }

    @Test
    fun emptyValuesAreSkipped() {
        assertEquals(emptyList(), dolphin.read("[General]\nISOPath0 =\n"))
    }

    @Test
    fun sourcesMissingWhatTheirFormatNeedsAreRefused() {
        assertFailsWith<IllegalArgumentException> { GameFolderSource("a.ini", SourceFormat.INI).read("[General]\n") }
        assertFailsWith<IllegalArgumentException> { GameFolderSource("a.xml", SourceFormat.XML_LIST).read("<a/>") }
    }

    @Test
    fun aHalfOpenSectionHeaderIsAKeyLineElsewhere() =
        assertEquals(
            emptyList(),
            dolphin.read("[General\nISOPath0 = /storage/emulated/0/Games\n"),
        )

    @Test
    fun aQuotedLinkIsRead() {
        val source = GameFolderSource("x", SourceFormat.INI, "UI", """Paths\\gamedirs\\\d+\\path""")
        val link = "content://com.android.externalstorage.documents/tree/1234-ABCD%3ARoms%2FSwitch"
        assertEquals(
            listOf("/storage/1234-ABCD/Roms/Switch"),
            source.read("[UI]\nPaths\\gamedirs\\1\\path=\"$link\"\n"),
        )
    }

    @Test
    fun aStringSetHoldsSeveralFolders() {
        val source = GameFolderSource("{app_data}/p.xml", SourceFormat.PREFS_SET, key = "GameList/Paths")
        val text = "<map><set name=\"GameList/Paths\"><string>/a</string><string>/b</string></set></map>"
        assertEquals(listOf("/a", "/b"), source.read(text))
        assertEquals(emptyList(), source.read("<map></map>"))
        assertFailsWith<IllegalArgumentException> { GameFolderSource("p.xml", SourceFormat.PREFS_SET) }
        assertFailsWith<IllegalArgumentException> { SaveRootSource("p.xml", SourceFormat.PREFS_SET, "k") }
    }
}
