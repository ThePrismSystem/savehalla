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
    fun aNewCardGetsTheTitleOfTheDatabase() {
        val guess = { name: String -> CardTitles.guessFor(target("/g/$name.chd", 3, "S", "S", "psx")) }
        val spyro = "Spyro - Year of the Dragon (USA)"
        assertEquals("$spyro.cue", guess(spyro))
        assertEquals("$spyro.cue", guess("$spyro (Rev 1)"))
        assertEquals("$spyro.cue", guess("$spyro (v1.1) [SCUS-94467]"))
        assertEquals("$spyro.cue", guess("$spyro [SCUS-94467]"))
        assertEquals("Lunar (USA).cue", guess("Lunar (USA) (Disc 1)"))
        assertEquals("Crash (Europe) (En,Fr,De).cue", guess("Crash (Europe) (En,Fr,De)"))
        assertEquals("Crash (USA, Europe).cue", guess("Crash (USA, Europe)"))
        // The database has another title for these, or none.
        assertNull(guess("Crash (USA) (Demo)"))
        assertNull(guess("Crash (Rev 1)"))
        assertNull(guess("Crash"))
    }

    @Test
    fun ofSeveralCardsTheFirstCounts() {
        val game = target("/g/Spyro (USA) (Rev 1).chd", 4, "SCUS-94467", "SCUS-94467", "psx")
        val hiding = "memcards/Spyro (USA) (Rev 1)_1.mcd"
        val real = "memcards/Spyro (USA)_1.mcd"
        val copy = "memcards/Copy of Spyro_1.mcd"
        val find = { listing: List<String> -> CardTitles.contentPathFor(game, { listOf("SCUS-94467") }, listing) }
        // The newest card is the first one listed. The title the game should have is no reason to take an older one.
        assertEquals("Copy of Spyro.cue", find(listOf(copy, hiding, real)))
        assertEquals("Spyro (USA).cue", find(listOf(real, copy)))
    }

    @Test
    fun slotTwoCardsAndOtherFilesAreSkipped() {
        val listing = listOf("memcards/Final Fantasy VII_2.mcd", "settings.ini")
        assertNull(CardTitles.contentPathFor(ff7, { error("read $it") }, listing))
    }
}
