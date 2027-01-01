package io.github.theprismsystem.savehalla.definitions

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.theprismsystem.savehalla.core.definitions.PreferenceCondition
import io.github.theprismsystem.savehalla.core.definitions.SaveRootSource
import io.github.theprismsystem.savehalla.core.definitions.Setting
import io.github.theprismsystem.savehalla.core.definitions.SettingFormat
import io.github.theprismsystem.savehalla.core.definitions.folders
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Android's own XML parser reads the emulators' settings files as the JVM's does in the core tests. */
@RunWith(AndroidJUnit4::class)
class XmlSourcesDeviceTest {
    @Test
    fun readsASaveRootFromPreferences() {
        val source =
            SaveRootSource(
                Setting("prefs.xml", SettingFormat.PREFS, key = "root", onlyIf = PreferenceCondition("mode", "3")),
            )
        val prefs =
            "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n" +
                "    <string name=\"root\">/storage/1234-ABCD/dolphin</string>\n" +
                "    <string name=\"mode\">3</string>\n</map>\n"
        assertEquals("/storage/1234-ABCD/dolphin", source.read(prefs))
    }

    @Test
    fun readsGameFoldersFromAnXmlList() {
        val source = Setting("settings.xml", SettingFormat.XML, element = "GamePaths/Entry")
        val xml = "<content><GamePaths><Entry>/storage/emulated/0/roms/wiiu</Entry></GamePaths></content>"
        assertEquals(listOf("/storage/emulated/0/roms/wiiu"), source.folders(xml))
    }

    @Test
    fun readsAGameFolderFromPreferences() {
        val source = Setting("prefs.xml", SettingFormat.PREFS, key = "game_path")
        val prefs = "<map><string name=\"game_path\">/storage/emulated/0/roms/3ds</string></map>"
        assertEquals(listOf("/storage/emulated/0/roms/3ds"), source.folders(prefs))
    }
}
