package io.github.theprismsystem.savehalla.core.definitions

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
    fun conditionOnATextPreferenceThatDiffers() {
        val source =
            SaveRootSource("prefs.xml", SourceFormat.PREFS_XML, "root", PreferenceCondition("mode", "custom"))
        val prefs = "<map><string name=\"root\">/storage/x</string><string name=\"mode\">default</string></map>"
        assertNull(source.read(prefs))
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
    fun gameFolderFormatsAreNotSaveRoots() {
        assertFailsWith<IllegalStateException> { SaveRootSource("x.ini", SourceFormat.INI).read("[General]\n") }
        assertFailsWith<IllegalArgumentException> { SaveRootSource("x.yml", SourceFormat.YAML_KEY).read("a: b\n") }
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
    fun aLinkToAnotherProviderNamesNoRoot() {
        val source = SaveRootSource("p.xml", SourceFormat.PREFS_XML, "root", subfolder = "config")
        assertNull(source.rootFrom("<map><string name=\"root\">content://com.example.cloud/tree/x</string></map>"))
    }
}
