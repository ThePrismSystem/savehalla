package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

/** What the records say is in RomM has to be there: after RomM lost it, a change of profile or a second build. */
class EmulatorSyncInRommTest : EmulatorSyncFixture() {
    private val other = "org.dolphinemu.other"
    private val builds = dolphin.copy(packages = listOf(pkg, other))

    private fun outcome(result: SyncResult) = assertIs<SyncResult.Ran>(result).outcome

    private fun unchanged() {
        answer = CollectResult.Collected("save.gci", "content", SaveChange.UNCHANGED, byteArrayOf(1))
    }

    /** RomM's list with everything uploaded so far. */
    private fun keepUploads() {
        remoteSaves =
            saves.mapIndexed { id, sent ->
                RommSave(
                    id + 1,
                    sent.fileName,
                    sent.slot,
                    "2026-12-23T10:00:00",
                    sent.contentHash,
                    sent.romId,
                    sent.emulator,
                    "dev-1",
                )
            }
    }

    @Test
    fun aSaveRommLostGoesUpAgain() {
        write(gci)
        assertEquals(BackupOutcome.Done(1, 0), outcome(sync(twoWay = twoWay())))
        unchanged()
        keepUploads()
        assertEquals(BackupOutcome.Done(0, 0), outcome(sync(twoWay = twoWay())))
        remoteSaves = emptyList()
        assertEquals(BackupOutcome.Done(1, 0), outcome(sync(twoWay = twoWay())))
        assertEquals(listOf("content", "content"), saves.map { it.contentHash })
    }

    @Test
    fun aListRommWontGiveChangesNothing() {
        write(gci)
        sync(twoWay = twoWay())
        unchanged()
        listFailure = RommException.Http(500, "busy")
        assertEquals(BackupOutcome.Done(0, 0), outcome(sync(twoWay = twoWay())))
        listFailure = RommException.Unauthorized()
        assertEquals(BackupOutcome.SignedOut, outcome(sync(twoWay = twoWay())))
    }

    /** Two-way sync whose settings change by [change] while RomM is asked for its saves. */
    private fun changingMeanwhile(change: (Settings) -> Settings): TwoWay {
        val asked = twoWay()
        val source =
            object : SaveSource by asked.source {
                override suspend fun saves(
                    romIds: List<Int>,
                    slot: String,
                    deviceId: String,
                ) = asked.source.saves(romIds, slot, deviceId).also { _ -> settings.update(change) }
            }
        return TwoWay(source, asked.puller, asked.running)
    }

    @Test
    fun aRunWhoseEmulatorIsTurnedOffOrModeChangesPullsNothing() {
        write(gci)
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        sync(twoWay = twoWay())
        unchanged()
        keepUploads()
        remoteSaves += remoteSaves.map { it.copy(id = 9, updatedAt = "2026-12-24T10:00:00", contentHash = "theirs") }
        val changes =
            listOf<(Settings) -> Settings>(
                { it.copy(watched = emptySet()) },
                { it.copy(mode = SyncMode.BACKUP_ONLY) },
            )
        changes.forEach { change ->
            val ran = assertIs<SyncResult.Ran>(sync(twoWay = changingMeanwhile(change)))
            assertEquals(0, ran.pulled)
            assertEquals(emptyList(), ran.deferred)
            settings.update { it.copy(watched = setOf(pkg), mode = SyncMode.TWO_WAY) }
        }
        assertEquals(1, assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).pulled)
    }

    @Test
    fun twoBuildsOfOneEmulatorHaveTheirOwnSlots() {
        write(gci)
        settings.update { it.copy(watched = setOf(pkg, other)) }
        sync(listOf(builds))
        sync(listOf(builds), forPackage = other)
        assertEquals(listOf("Thor (dev-1) $pkg", "Thor (dev-1) $other"), saves.map { it.slot })
    }

    @Test
    fun oneEmulatorHasItsOwnSlotToo() {
        write(gci)
        sync(listOf(builds))
        assertEquals("Thor (dev-1) $pkg", saves.single().slot)
        // In two-way sync all of them share one.
        assertEquals("autosave", settings.read().copy(mode = SyncMode.TWO_WAY).uploadSlot("dev-1", pkg))
    }

    @Test
    fun aChangeOfProfileCollectsTheSavesAgain() {
        write(gci)
        settings.update { it.copy(profiles = mapOf(pkg to "1")) }
        sync()
        assertEquals(1, requests.size)
        sync()
        assertEquals(1, requests.size)
        settings.update { it.copy(profiles = mapOf(pkg to "2")) }
        answer = CollectResult.Collected("save.gci", "second", SaveChange.CHANGED, byteArrayOf(2))
        assertEquals(BackupOutcome.Done(1, 0), outcome(sync()))
        assertEquals("2", requests.last().profile)
        sync()
        assertEquals(2, requests.size)
    }

    @Test
    fun aRecordFromBeforeProfilesWereNotedTakesTheOneInUse() {
        write(gci)
        settings.update { it.copy(profiles = mapOf(pkg to "1")) }
        sync()
        records.update { all -> all.copy(games = all.games.mapValues { it.value.copy(profile = null) }) }
        sync()
        assertEquals(1, requests.size)
        assertEquals("1", records.read().game(pkg, disc.path)?.profile)
    }

    @Test
    fun anotherProfilesSaveIsAskedAboutInTwoWaySync() {
        write(gci)
        settings.update { it.copy(profiles = mapOf(pkg to "1"), mode = SyncMode.TWO_WAY) }
        sync(twoWay = twoWay())
        keepUploads()
        settings.update { it.copy(profiles = mapOf(pkg to "2")) }
        answer = CollectResult.Collected("save.gci", "second", SaveChange.CHANGED, byteArrayOf(2))
        sync(twoWay = twoWay())
        assertEquals(1, saves.size)
        assertEquals(1, records.read().conflicts.size)
    }

    @Test
    fun aMovedGameWithANewRommGameGoesUpThoughSigilKnowsTheSave() {
        write(gci)
        sync()
        unchanged()
        val moved = File(games, "Renamed.iso")
        disc.renameTo(moved)
        identities[moved.name] = gshe
        roms[0] = rom(8, "47534845")
        now += DAY
        assertEquals(BackupOutcome.Done(1, 0), outcome(sync()))
        assertEquals(8, saves.last().romId)
        assertNotEquals(saves.first().romId, saves.last().romId)
    }
}
