package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/** The game folders the player chooses. A change rescans the library at the next sync, not the next day. */
class GameFolders(
    private val settings: JsonFileStore<Settings>,
    private val times: JsonFileStore<RefreshTimes>,
) {
    fun add(path: String) {
        settings.update { it.copy(gameFolders = (it.gameFolders + path).distinct()) }
        rescan()
    }

    fun remove(path: String) {
        settings.update { it.copy(gameFolders = it.gameFolders - path) }
        rescan()
    }

    private fun rescan() {
        times.update { it.copy(libraryMs = 0) }
    }
}
