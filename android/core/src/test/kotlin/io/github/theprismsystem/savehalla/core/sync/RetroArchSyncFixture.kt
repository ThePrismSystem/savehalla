package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import kotlinx.coroutines.runBlocking
import java.io.File

/** A RetroArch with one Game Boy Advance game, played in mGBA. */
abstract class RetroArchSyncFixture : EmulatorSyncFixture() {
    protected val raPkg = "com.retroarch.aarch64"
    protected val ra = File(dir, "retroarch").apply { mkdirs() }
    protected val raData = File(dir, "retroarch-data")
    protected val quest = GameIdentity("gba", "AGBQUEST", "AGBQUEST", "AGBQUEST", 0)
    protected val retroarch =
        EmulatorDefinition(
            "retroarch",
            "RetroArch",
            listOf(raPkg),
            "libretro",
            listOf("gb", "gba", "n64"),
            mapOf("gb" to listOf("gb"), "gba" to listOf("gba"), "n64" to listOf("n64")),
            listOf(ra.path),
            states = listOf(StateRule("", "^(?<id>.+)\\.state(?<slot>\\d*)$", IdForm.CONTENT_STEM, ".state.auto")),
            perCore = true,
        )
    protected val raConfig =
        "content_history_directory = \"${raData.path}\"\n" +
            "libretro_info_path = \"${raData.path}/info\"\n"
    protected val webdav = "cloud_sync_enable = \"true\"\ncloud_sync_driver = \"webdav\"\n"

    protected fun retroArchGame(
        history: Boolean = true,
        config: String = raConfig,
    ): File {
        settings.update { it.copy(watched = setOf(raPkg), serverUrl = "https://romm.example") }
        val game = File(games, "Quest (USA).gba").apply { writeText("rom") }
        identities[game.name] = quest
        roms += rom(9, "AGBQUEST", platform = "gba")
        write("retroarch.cfg", config, ra)
        File(raData, "info/mgba_libretro.info").apply { parentFile.mkdirs() }.writeText("corename = \"mGBA\"\n")
        if (history) {
            File(raData, "content_history.lpl")
                .writeText(
                    "{\"items\":[{\"path\":\"${game.path}\",\"core_path\":\"/cores/mgba_libretro_android.so\"}]}",
                )
        }
        return game
    }

    protected fun raSync() = sync(listOf(dolphin, retroarch), forPackage = raPkg)

    protected fun version(
        romId: Int,
        layout: String,
        hash: String = "older",
    ) = RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", hash, romId, layout, "dev-2")

    protected fun restore(
        definitions: List<EmulatorDefinition>,
        pkg: String,
        game: File,
        version: RommSave,
    ): RestoreOutcome {
        val sync = glanceSync(definitions)
        val versions = Versions(twoWay().puller, access, { sync.glance(it, access) }, { emptyList() }, { false })
        return runBlocking { versions.restore(game.path, version, pkg) }
    }
}
