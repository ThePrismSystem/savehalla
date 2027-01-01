package io.github.theprismsystem.savehalla.core.backup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SyncedAsTest {
    private val record = GameRecord(1, contentHash = "abc", slot = "Thor", layout = "eden", syncedSaveAt = "2026-12-24")

    @Test
    fun aSyncedSaveIsKnownByItsRecord() {
        val synced = checkNotNull(SyncedAs.of(record))
        assertEquals("Thor" to "2026-12-24", synced.slot to synced.updatedAt)
        // A record from an older version doesn't say the layout RomM has it in. It was the emulator's own.
        assertEquals("eden", synced.layout)
        assertEquals("peanuts", SyncedAs.of(record.copy(syncedLayout = "peanuts"))?.layout)
    }

    @Test
    fun oneThatNeverSyncedIsNot() {
        assertNull(SyncedAs.of(null as GameRecord?))
        assertNull(SyncedAs.of(record.copy(slot = null)))
        assertNull(SyncedAs.of(record.copy(contentHash = null)))
    }
}
