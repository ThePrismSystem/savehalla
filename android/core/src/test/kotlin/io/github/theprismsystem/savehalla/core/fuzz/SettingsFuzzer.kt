package io.github.theprismsystem.savehalla.core.fuzz

import io.github.theprismsystem.savehalla.core.definitions.GameFolderSource
import io.github.theprismsystem.savehalla.core.definitions.NetherSx2Games
import io.github.theprismsystem.savehalla.core.definitions.PreferenceCondition
import io.github.theprismsystem.savehalla.core.definitions.PrefsXml
import io.github.theprismsystem.savehalla.core.definitions.SaveRootSource
import io.github.theprismsystem.savehalla.core.definitions.SourceFormat
import java.io.IOException

/**
 * Jazzer's target for the emulator settings files SaveHalla reads: any text, read the ways the
 * shipped definitions read their files. A sync stops with the message of an IOException, so that is all a
 * text may make one throw.
 */
object SettingsFuzzer {
    private val saveRoots =
        listOf(
            SaveRootSource("f", SourceFormat.TEXT, subfolder = "config"),
            SaveRootSource("f", SourceFormat.INI, "Paths\\save_directory", section = "UI"),
            SaveRootSource("f", SourceFormat.TOML, "content_root", section = "Storage"),
            SaveRootSource("f", SourceFormat.YAML_KEY, "pref-path"),
            SaveRootSource(
                "f",
                SourceFormat.PREFS_XML,
                "customUserDirPath",
                PreferenceCondition("userDirectoryMode", "3"),
            ),
        )
    private val gameFolders =
        listOf(
            GameFolderSource("f", SourceFormat.INI, section = "UI", keyPattern = "Paths\\\\gamedirs\\\\\\d+\\\\path"),
            GameFolderSource("f", SourceFormat.XML_LIST, element = "GamePaths/Entry"),
            GameFolderSource("f", SourceFormat.PREFS_JSON_LIST, key = "game_path"),
            GameFolderSource("f", SourceFormat.PREFS_XML, key = "game_path"),
            GameFolderSource("f", SourceFormat.PREFS_SET, key = "game_path"),
        )

    @JvmStatic
    fun fuzzerTestOneInput(input: ByteArray) {
        NetherSx2Games.serials(input)
        val text = input.decodeToString()
        saveRoots.forEach {
            unlessUnreadable { it.read(text) }
            unlessUnreadable { it.rootFrom(text, "/storage/emulated/0/Android/data/org.example") }
        }
        gameFolders.forEach { unlessUnreadable { it.read(text) } }
        unlessUnreadable {
            PrefsXml(text).run {
                text("game_path")
                flag("enabled", false)
                value("userDirectoryMode")
                withPrefix("folder_save_")
            }
        }
    }

    private fun unlessUnreadable(read: () -> Unit) {
        try {
            read()
        } catch (_: IOException) {
            // What a sync reports and stops at.
        }
    }
}
