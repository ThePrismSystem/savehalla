package io.github.theprismsystem.savehalla.core.fuzz

import io.github.theprismsystem.savehalla.core.definitions.NetherSx2Games
import io.github.theprismsystem.savehalla.core.definitions.PreferenceCondition
import io.github.theprismsystem.savehalla.core.definitions.PrefsXml
import io.github.theprismsystem.savehalla.core.definitions.SaveRootSource
import io.github.theprismsystem.savehalla.core.definitions.Setting
import io.github.theprismsystem.savehalla.core.definitions.SettingFormat
import io.github.theprismsystem.savehalla.core.definitions.folders
import java.io.IOException

/**
 * Jazzer's target for the emulator settings files SaveHalla reads: any text, read the ways the
 * shipped definitions read their files. A sync stops with the message of an IOException, so that is all a
 * text may make one throw.
 */
object SettingsFuzzer {
    private val saveRoots =
        listOf(
            SaveRootSource(Setting("f", SettingFormat.TEXT), subfolder = "config"),
            SaveRootSource(Setting("f", SettingFormat.INI, key = "Paths\\save_directory", section = "UI")),
            SaveRootSource(Setting("f", SettingFormat.TOML, key = "content_root", section = "Storage")),
            SaveRootSource(Setting("f", SettingFormat.YAML, key = "pref-path")),
            SaveRootSource(
                Setting(
                    "f",
                    SettingFormat.PREFS,
                    key = "customUserDirPath",
                    onlyIf = PreferenceCondition("userDirectoryMode", "3"),
                ),
            ),
        )
    private val gameFolders =
        listOf(
            Setting("f", SettingFormat.INI, section = "UI", keyPattern = "Paths\\\\gamedirs\\\\\\d+\\\\path"),
            Setting("f", SettingFormat.XML, element = "GamePaths/Entry"),
            Setting("f", SettingFormat.PREFS_LIST, key = "game_path"),
            Setting("f", SettingFormat.PREFS, key = "game_path"),
            Setting("f", SettingFormat.PREFS_OBJECT, key = "card", section = "config.global"),
        )

    @JvmStatic
    fun fuzzerTestOneInput(input: ByteArray) {
        NetherSx2Games.serials(input)
        val text = input.decodeToString()
        saveRoots.forEach {
            unlessUnreadable { it.read(text) }
            unlessUnreadable { it.rootFrom(text, "/storage/emulated/0/Android/data/org.example") }
        }
        gameFolders.forEach { unlessUnreadable { it.folders(text) } }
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
