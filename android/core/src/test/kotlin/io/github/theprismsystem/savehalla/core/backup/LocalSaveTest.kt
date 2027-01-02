package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.entry
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gale
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.romm.RommSave
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalSaveTest {
    private val record = GameRecord(1, contentHash = "synced", slot = "autosave", syncedSaveAt = "2026-12-22T10:00:00")
    private val here = CollectResult.Collected("s", "synced", SaveChange.CHANGED, byteArrayOf(1))
    private val theirs =
        RommSave(70, "s", "autosave", "2026-12-23T10:00:00", "theirs", 1, "dolphin_standalone", "dev-2")
    private val plan = BackupPlan(emptyList(), emptyList())

    @Test
    fun onlyTheSaveLastSyncedIsTheOneOfTheRecord() {
        assertTrue(record.isOf(here))
        assertFalse(record.isOf(here.copy(contentHash = "played")))
        assertFalse(record.copy(putBackHere = true).isOf(here))
        assertFalse(record.copy(copyOf = CopyOf("org.a", "copied", "synced", "copied")).isOf(here))
        assertFalse(record.copy(slot = "Thor").isOf(here))
        assertFalse(null.isOf(here))
    }

    @Test
    fun anotherProfilesSaveIsNotOlder() {
        assertTrue(plan.isOlder(gshe, record, here, theirs))
        assertFalse(plan.copy(otherProfile = setOf(gshe.game.path)).isOlder(gshe, record, here, theirs))
        assertFalse(plan.isOlder(gshe, record, here, theirs.copy(updatedAt = "2026-12-21T10:00:00")))
    }

    @Test
    fun aCardIsSharedWhenAnotherGameHasItToo() {
        fun isShared(
            file: String,
            others: String,
        ) = plan
            .copy(
                entries =
                    mapOf(
                        gshe.game.path to mapOf(file to entry(file)),
                        gale.game.path to mapOf(others to entry(others)),
                    ),
            ).isOnSharedCard(gshe)
        assertTrue(isShared("a.raw", "a.raw"))
        assertFalse(isShared("a.raw", "b.raw"))
        assertFalse(isShared("a.gci", "a.gci"))
        assertTrue(isShared("saves/Flycast/vmu_save_A1.bin", "b.raw"))
        assertFalse(plan.isOnSharedCard(gshe))
    }
}
