package io.github.theprismsystem.savehalla.core.definitions

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SaveRootSourceTest {
    @Test
    fun conditionOnATextPreference() {
        val source =
            SaveRootSource("prefs.xml", SourceFormat.PREFS_XML, "root", PreferenceCondition("mode", "custom"))
        val prefs = "<map><string name=\"root\">/storage/x</string><string name=\"mode\">custom</string></map>"
        assertEquals("/storage/x", source.read(prefs))
    }

    @Test
    fun aFolderStoredAsAStringSetIsRead() {
        // melonDS keeps folders this way; a save root stored so would otherwise read as nothing.
        val source = SaveRootSource("prefs.xml", SourceFormat.PREFS_XML, "root")
        // Indented as Android writes the file.
        val prefs = "<map>\n    <set name=\"root\">\n        <string>/storage/x</string>\n    </set>\n</map>"
        assertEquals("/storage/x", source.read(prefs))
    }

    @Test
    fun conditionOnATextPreferenceThatDiffers() {
        val source =
            SaveRootSource("prefs.xml", SourceFormat.PREFS_XML, "root", PreferenceCondition("mode", "custom"))
        val prefs = "<map><string name=\"root\">/storage/x</string><string name=\"mode\">default</string></map>"
        assertNull(source.read(prefs))
    }

    private val contentRoot =
        SaveRootSource("xenia-canary.config.toml", SourceFormat.TOML, "content_root", section = "Storage")

    @Test
    fun tomlValueLeavesOutItsComment() {
        // XenDroid's default config, padded and commented as it ships (assets/config/default_config.toml).
        val line =
            "content_root = \"\"                                 " +
                "\t# Root path for guest content storage (saves, etc.)"
        assertNull(contentRoot.read("[Storage]\n$line\n"))
        assertEquals("/storage/sd/x", contentRoot.read("[Storage]\ncontent_root = \"/storage/sd/x\"   # a note\n"))
        assertEquals("/storage/sd/#x", contentRoot.read("[Storage]\ncontent_root = '/storage/sd/#x' # a note\n"))
        assertEquals("/storage/sd/x", contentRoot.read("[Storage]\ncontent_root = '/storage/sd/x'\n"))
        // Hand-edited lines: one without quotes, and one whose quote is never closed.
        assertEquals("/storage/sd/x", contentRoot.read("[Storage]\ncontent_root = /storage/sd/x # a note\n"))
        assertNull(contentRoot.read("[Storage]\ncontent_root = \"/storage/sd/x\n"))
    }

    private val prefPath = SaveRootSource("{android_data}/files/config.yml", SourceFormat.YAML_KEY, "pref-path")

    @Test
    fun readsAYamlKey() {
        assertEquals(
            "/storage/1234-ABCD/Vita3K",
            prefPath.read("---\nbackend-renderer: Vulkan\npref-path: /storage/1234-ABCD/Vita3K/\n"),
        )
    }

    @Test
    fun yamlKeyInAnotherSectionIsIgnored() {
        assertNull(prefPath.read("other:\n  pref-path: /nope\n"))
    }

    @Test
    fun quotedYamlValueLosesItsQuotes() {
        assertEquals("/a b", prefPath.read("pref-path: \"/a b\"\n"))
        assertEquals("/c", prefPath.read("pref-path: '/c'\n"))
    }

    @Test
    fun emptyYamlValueIsNull() {
        assertNull(prefPath.read("pref-path: ''\n"))
    }

    @Test
    fun quotedYamlValuesLoseTheirQuotes() {
        assertEquals("/storage/Vita3K", prefPath.read("pref-path: \"/storage/Vita3K/\"\n"))
        assertEquals("/storage/Vita3K", prefPath.read("pref-path: '/storage/Vita3K'\n"))
    }

    @Test
    fun yamlWithoutTheKeyNamesNoRoot() = assertEquals(null, prefPath.read("backend-renderer: Vulkan\n"))

    @Test
    fun gameFolderFormatsAndMissingKeysFailWhenBuilt() {
        assertFailsWith<IllegalArgumentException> { SaveRootSource("x.xml", SourceFormat.XML_LIST) }
        assertFailsWith<IllegalArgumentException> { SaveRootSource("x.ini", SourceFormat.INI) }
        assertFailsWith<IllegalArgumentException> { SaveRootSource("x.yml", SourceFormat.YAML_KEY) }
    }

    @Test
    fun iniKeyIsReadFromItsOwnSection() {
        val source = SaveRootSource("config.ini", SourceFormat.INI, "Paths\\save_directory", section = "UI")
        val text =
            "[Other]\nPaths\\save_directory=/wrong\n[UI]\nPaths\\save_directory\\default=false\n" +
                "Paths\\save_directory = \"/storage/1234-ABCD/A=B\"\n"
        assertEquals("/storage/1234-ABCD/A=B", source.read(text))
        assertNull(source.read("[UI]\nPaths\\save_directory=\n"))
        // A line that opens a section without closing it isn't a section.
        assertNull(source.read("[Other]\n[UI\nPaths\\save_directory=/wrong\n"))
    }

    @Test
    fun aSubfolderGoesUnderTheNamedFolder() {
        val source = SaveRootSource("p.xml", SourceFormat.PREFS_XML, "systemDir", subfolder = "config")
        val prefs = "<map><string name=\"systemDir\">/storage/1A2B-3C4D/roms/ps3</string></map>"
        assertEquals("/storage/1A2B-3C4D/roms/ps3/config", source.rootFrom(prefs))
    }

    @Test
    fun aLinkBecomesAPath() {
        val source = SaveRootSource("p.xml", SourceFormat.PREFS_XML, "root")
        val link = "content://com.android.externalstorage.documents/tree/primary%3AEmu"
        val prefs = "<map><string name=\"root\">$link</string></map>"
        assertEquals("/storage/emulated/0/Emu", source.rootFrom(prefs))
    }

    @Test
    fun noValueNoRoot() {
        assertNull(SaveRootSource("p.xml", SourceFormat.PREFS_XML, "root", subfolder = "config").rootFrom("<map/>"))
    }

    @Test
    fun aLinkSaveHallaCantFollowThrows() {
        val source = SaveRootSource("p.xml", SourceFormat.PREFS_XML, "root", subfolder = "config")
        val prefs = { value: String -> "<map><string name=\"root\">$value</string></map>" }
        listOf("content://com.example.cloud/tree/x", "saf://t%").forEach {
            val error = assertFailsWith<IOException> { source.rootFrom(prefs(it), "/base") }
            assertEquals("The emulator's settings name a folder SaveHalla can't reach: $it", error.message)
        }
        assertNull(source.rootFrom(prefs("relative")))
    }

    @Test
    fun aFixedFolderNeedsThePreferenceItStandsFor() {
        assertFailsWith<IllegalArgumentException> { SaveRootSource("x", SourceFormat.PREFS_XML, folder = "/a") }
        val mode = PreferenceCondition("mode", "1")
        assertFailsWith<IllegalArgumentException> { SaveRootSource("x", SourceFormat.INI, "k", mode, folder = "/a") }
        assertFailsWith<IllegalArgumentException> { SaveRootSource("x", SourceFormat.INI) }
        val source = SaveRootSource("x", SourceFormat.PREFS_XML, onlyIf = mode, folder = "/a")
        assertEquals("/a", source.read("<map><int name=\"mode\" value=\"1\" /></map>"))
        assertEquals(null, source.read("<map><int name=\"mode\" value=\"0\" /></map>"))
    }

    @Test
    fun onlyAFolderOfTheGivenNameIsTheOneInside() {
        val source = SaveRootSource("x", SourceFormat.TEXT, ownFolder = "PSP")
        assertEquals("/sd/games", source.rootFrom("/sd/games/psp/"))
        assertEquals("/sd/games", source.rootFrom("/sd/games"))
        assertEquals("/sd/games/in", source.copy(subfolder = "in").rootFrom("/sd/games"))
    }

    @Test
    fun iniNamesMatchInAnyCase() {
        val source = SaveRootSource("x", SourceFormat.INI, "NANDRootPath", section = "General")
        assertEquals("/nand", source.read("[Other]\nNANDRootPath = /no\n[general]\nnandrootpath = /nand\n"))
    }
}
