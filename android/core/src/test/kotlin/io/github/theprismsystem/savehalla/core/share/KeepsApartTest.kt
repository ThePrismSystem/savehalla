package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeepsApartTest {
    private val game = gshe.copy(game = gshe.game.copy(platform = "psx"))
    private val settings =
        Settings(
            serverUrl = "https://romm.example",
            deviceId = "dev-1",
            backupStarted = true,
            watched = setOf("a", "b"),
            mode = SyncMode.TWO_WAY,
        )
    private val other = GameRecord(game.romId, slot = "autosave", layout = "armsx1")

    private fun isApart(
        record: GameRecord = other,
        pkg: String = "b",
        path: String = game.game.path,
        with: Settings = settings,
    ): Boolean {
        val records = SyncRecords(games = mapOf(GameKey(pkg, path) to record))
        return with.keepsApart(GameKey("a", game.game.path), game, "duckstation", records)
    }

    @Test
    fun anotherEmulatorThatCouldUseTheSaveHasItsOwn() = assertTrue(isApart())

    @Test
    fun nothingElseKeepsApart() {
        assertFalse(isApart(pkg = "a"))
        assertFalse(isApart(pkg = "turned off"))
        assertFalse(isApart(path = "/another"))
        assertFalse(isApart(other.copy(romId = 99)))
        assertFalse(isApart(other.copy(slot = "Thor")))
        assertFalse(isApart(other.copy(layout = "duckstation")))
        assertFalse(isApart(other.copy(layout = "hakux")))
        assertFalse(isApart(with = settings.copy(sameSaves = SameSaves(all = true))))
        assertFalse(isApart(with = settings.copy(mode = SyncMode.BACKUP_ONLY)))
    }
}
