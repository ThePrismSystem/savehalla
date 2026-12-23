package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.target
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CardTitlesTest {
    private val ff7 = target("/g/Final Fantasy VII (Disc 1).chd", 1, "SCUS-94163", "SCUS-94163", "psx")
    private val cards =
        mapOf(
            "memcards/Crash Bandicoot_1.mcd" to listOf("SCUS-94900"),
            "memcards/Final Fantasy VII_1.mcd" to listOf("SCUS-94163"),
            "memcards/shared_card_1.mcd" to listOf("SCUS-94163"),
        )

    @Test
    fun findsCardWithGamesSerial() {
        assertEquals(
            "Final Fantasy VII.cue",
            CardTitles.contentPathFor(ff7, { cards.getValue(it) }, cards.keys.toList()),
        )
    }

    @Test
    fun noCardGivesNull() {
        val other = target("/g/other.chd", 2, "SLUS-00001", "SLUS-00001", "psx")
        assertNull(CardTitles.contentPathFor(other, { cards.getValue(it) }, cards.keys.toList()))
    }

    @Test
    fun sharedCardIsNotATitle() {
        val shared = listOf("memcards/shared_card_1.mcd")
        assertNull(CardTitles.contentPathFor(ff7, { cards.getValue(it) }, shared))
    }

    @Test
    fun slotTwoCardsAndOtherFilesAreSkipped() {
        val listing = listOf("memcards/Final Fantasy VII_2.mcd", "settings.ini")
        assertNull(CardTitles.contentPathFor(ff7, { error("read $it") }, listing))
    }
}
