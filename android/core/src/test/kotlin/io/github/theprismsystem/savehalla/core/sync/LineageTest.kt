package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncedRow
import io.github.theprismsystem.savehalla.core.romm.RommSave
import kotlin.test.Test
import kotlin.test.assertEquals

/** What tells that a save in RomM was made from the one here, which has the ID 5. */
class LineageTest {
    private val family = setOf(DUCK, SWAN)
    private val record = GameRecord(1, contentHash = "5", syncedSaveAt = at(5), syncedRow = SyncedRow.of(row(5)))

    private fun at(minute: Int) = "2026-12-23T10:%02d:00".format(minute)

    private fun row(
        id: Int,
        from: Int? = null,
        layout: String = DUCK,
    ) = RommSave(id, "s.srm", "autosave", at(id), "$id", 1, layout, "phone", madeFrom = from)

    private val base = row(5)

    /** The line of the last of [rows]. */
    private fun line(
        vararg rows: RommSave,
        of: GameRecord = record,
    ) = SlotSaves(rows.toList()).lineTo(rows.last(), of, DUCK, family)

    @Test
    fun labelsThatLeadToTheSaveHereProveIt() {
        assertEquals(Line.PROVEN, line(base, row(6, 5)))
        assertEquals(Line.PROVEN, line(base, row(6, 5, SWAN), row(8, 6)))
        // Another line in between doesn't matter.
        assertEquals(Line.PROVEN, line(base, row(6, null, SWAN), row(7, 5)))
    }

    @Test
    fun aLineThatPassesTheSaveHereIsAnother() {
        assertEquals(Line.UNKNOWN, line(row(4), base, row(6, 4)))
        assertEquals(Line.UNKNOWN, line(base, row(6, 4)))
        assertEquals(Line.UNKNOWN, line(row(3), row(4, 3), base, row(7, 4), row(8, 7)))
    }

    @Test
    fun aGapAfterTheSaveHereIsAnotherLine() {
        assertEquals(Line.UNKNOWN, line(base, row(8, 7)))
    }

    @Test
    fun withoutLabelsOneLayoutIsOneLine() {
        assertEquals(Line.LIKELY, line(base, row(6)))
        assertEquals(Line.LIKELY, line(base, row(6), row(7, 6)))
        assertEquals(Line.UNKNOWN, line(base, row(6, null, SWAN), row(7)))
        assertEquals(Line.UNKNOWN, line(base, row(6, null, SWAN)))
        // Saves that none of these emulators can use say nothing, nor do those from before.
        assertEquals(Line.LIKELY, line(base, row(6, null, "another"), row(7)))
        assertEquals(Line.LIKELY, line(row(4, null, SWAN), base, row(7)))
    }

    @Test
    fun anOldSaveThatRommDroppedLeavesOneLine() {
        assertEquals(Line.LIKELY, line(row(7, 6), row(8, 7)))
        assertEquals(Line.UNKNOWN, line(row(7, 6, SWAN), row(8, 7)))
        val ofSwan = record.copy(syncedLayout = SWAN)
        assertEquals(Line.UNKNOWN, line(row(7, 6), row(8, 7), of = ofSwan))
        assertEquals(Line.LIKELY, line(row(7, 6, SWAN), row(8, 7, SWAN), of = ofSwan))
        assertEquals(Line.LIKELY, line(row(8, 7, SWAN), of = record.copy(layout = SWAN)))
    }

    /** RomM can have lost all saves, and then got an old one from another device. That one tells nothing of itself. */
    @Test
    fun aLineThatStartsAnewAfterTheSaveHereIsGoneIsAskedAbout() {
        assertEquals(Line.UNKNOWN, line(row(6)))
        assertEquals(Line.UNKNOWN, line(row(7), row(8, 7)))
        assertEquals(Line.UNKNOWN, line(row(7, 8), row(8, 7)))
        assertEquals(Line.UNKNOWN, line(row(7), row(8, 7), of = record.copy(syncedRow = null)))
    }

    /** RomM drops the oldest first, so an older one that is still there says that it went back to a backup. */
    @Test
    fun aSaveThatRommLostIsNoOldOne() {
        assertEquals(Line.UNKNOWN, line(row(4), row(6)))
        assertEquals(Line.UNKNOWN, line(row(4), row(6), of = record.copy(syncedRow = null)))
        // RomM keeps the saves of another file extension apart. An older record doesn't tell which one it was.
        val zip = row(4).copy(fileName = "s.zip")
        assertEquals(Line.LIKELY, line(zip, row(8, 7)))
        assertEquals(Line.UNKNOWN, line(zip, row(8, 7), of = record.copy(syncedRow = null)))
        assertEquals(Line.UNKNOWN, line(row(4).copy(fileName = "s.SRM"), row(8, 7)))
        // The ID of the save here is another one's by now.
        assertEquals(Line.UNKNOWN, line(base.copy(contentHash = "other")))
        assertEquals(Line.UNKNOWN, line(base.copy(contentHash = "other", updatedAt = at(9))))
    }

    @Test
    fun aRowThatWasMovedUpIsAnOldSave() {
        assertEquals(Line.UNKNOWN, line(base, row(4).copy(updatedAt = at(9))))
        assertEquals(Line.UNKNOWN, line(base, row(6, 5).copy(updatedAt = at(1))))
    }

    /** As the player or another app can write it. */
    @Test
    fun aLabelThatPointsForwardSaysNothing() {
        assertEquals(Line.LIKELY, line(base, row(7, 8), row(8, 7)))
        assertEquals(Line.LIKELY, line(base, row(6, 6)))
    }

    private companion object {
        const val DUCK = "duckstation"
        const val SWAN = "swanstation"
    }
}
