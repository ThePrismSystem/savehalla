package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.backup.withSigilState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The save file stands in for a card that other games save to as well. */
class SharedCardSyncTest : TwoWaySyncFixture() {
    private fun anotherGameSaved(hash: String = "synced") {
        File(root, gci(game)).setLastModified(System.currentTimeMillis() + 60_000)
        collected = CollectResult.Collected("save.gci", hash, SaveChange.UNCHANGED, byteArrayOf(7))
    }

    private fun giveState(state: Byte) =
        records.update { it.withSigilState(PKG, checkNotNull(game.game.identity), LAYOUT, byteArrayOf(state)) }

    private fun statesGiven() =
        restores.map {
            it.collect.state
                ?.toList()
                .orEmpty()
        }

    @Test
    fun anotherGamesSaveOnTheCardIsNoChangeOfThisGame() {
        synced()
        anotherGameSaved()
        source.saves = listOf(remote("theirs"))
        sync()
        assertEquals(emptyMap(), records.read().conflicts)
        assertEquals(1, restores.size)
        assertEquals(emptyList(), uploads)
        assertEquals("theirs", record().contentHash)
    }

    @Test
    fun anOlderSaveInRommIsStillAskedAbout() {
        synced()
        records.update { all -> all.withGame(game.game.path, 1, PKG) { it.copy(syncedSaveAt = "2026-12-24T10:00:00") } }
        anotherGameSaved()
        source.saves = listOf(remote("theirs"))
        sync()
        assertEquals(setOf(saveKey), records.read().conflicts.keys)
        assertEquals(0, restores.size)
    }

    @Test
    fun aSaveThatThePlayerPutBackIsStillAskedAbout() {
        synced()
        records.update { all -> all.withGame(game.game.path, 1, PKG) { it.copy(putBackHere = true) } }
        anotherGameSaved()
        source.saves = listOf(remote("theirs"))
        sync()
        assertEquals(setOf(saveKey), records.read().conflicts.keys)
    }

    @Test
    fun aCardThatChangedSinceSigilSawItIsReadAgain() {
        synced()
        giveState(1)
        anotherGameSaved()
        source.saves = listOf(remote("theirs"))
        restoreResult = RestoreResult.Refused(Refusal.Uncollected("vmu_save_A1.bin"))
        afterRestore = { if (restores.size == 2) restoreResult = RestoreResult.Restored(byteArrayOf(9)) }
        sync()
        assertEquals(listOf(listOf<Byte>(1), listOf<Byte>(7)), statesGiven())
        assertNull(record().problem)
        assertEquals("theirs", record().contentHash)
    }

    @Test
    fun aCardThatStaysUnreadIsReportedAfterOneMoreTry() {
        synced()
        anotherGameSaved()
        source.saves = listOf(remote("theirs"))
        restoreResult = RestoreResult.Refused(Refusal.Uncollected("vmu_save_A1.bin"))
        sync()
        assertEquals(2, restores.size)
        assertEquals(Refusal.Uncollected("vmu_save_A1.bin").message, record().problem)
    }
}
