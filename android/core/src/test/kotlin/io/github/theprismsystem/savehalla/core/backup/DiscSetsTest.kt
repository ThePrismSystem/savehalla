package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.entry
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.snapshot
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.target
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DiscSetsTest {
    private val first = target("/g/Final Fantasy VII (USA) (Disc 1).chd", 5, "SCUS-94163", "SCUS-94163", "psx")
    private val second = target("/g/Final Fantasy VII (USA) (Disc 2).chd", 5, "SCUS-94164", "SCUS-94164", "psx")
    private val third = target("/g/final fantasy vii (usa) [CD3 of 3].chd", 5, "SCUS-94165", "SCUS-94165", "psx")

    @Test
    fun discsOfOneGameSyncAsOne() {
        val joined = DiscSets.join(listOf(second.copy(matchedBy = MatchedBy.ID), third, first)).single()
        assertEquals(first.game, joined.game)
        assertEquals(listOf(second.game, third.game), joined.otherDiscs)
        assertEquals(listOf("SCUS-94163", "SCUS-94164", "SCUS-94165"), joined.discIds)
        assertEquals(listOf(first, second, third).map { it.game.path }, joined.paths)
        assertEquals(MatchedBy.HASH, joined.matchedBy)
    }

    @Test
    fun otherFilesStayApart() {
        val alone = first.copy(romId = 6)
        val copy = second.copy(game = second.game.copy(path = "/other/Final Fantasy VII (USA) (Disc 2).chd"))
        val plain = target("/g/Quest.gba", 7, "AGBQ", "AGBQ", "gba")
        val hack = target("/g/Quest (Hack).gba", 7, "AGBQ", "AGBQ", "gba")
        val all = listOf(alone, second, copy, plain, hack)
        assertEquals(all, DiscSets.join(all))
        assertEquals(emptyList(), plain.discIds)
    }

    @Test
    fun namesLoseOnlyTheirDiscNumber() {
        assertEquals("Lunar (USA) (Rev 1)", DiscSets.nameWithoutDisc("Lunar (USA) (Disc 2) (Rev 1)"))
        assertEquals("Panzer Dragoon Saga", DiscSets.nameWithoutDisc("Panzer Dragoon Saga (Disk B)"))
        assertNull(DiscSets.nameWithoutDisc("Discworld (USA)"))
    }

    /** RetroArch names a state after the disc that was in, and DuckStation after that disc's serial. */
    @Test
    fun aStateOfAnyDiscIsTheGames() {
        val game = DiscSets.join(listOf(first, second)).single()
        val rules =
            listOf(
                StateRule("ra", "^(?<id>.+)\\.state(?<slot>\\d*)$", IdForm.CONTENT_STEM),
                StateRule("duck", "^(?<id>.+)_(?<slot>\\d+)\\.sav$", IdForm.TITLE_ID),
            )
        val definition = dolphin.copy(states = rules)
        assertEquals(3, definition.stateSlot("Final Fantasy VII (USA) (Disc 2).state3", game, "ra")?.second)
        assertEquals(2, definition.stateSlot("SCUS-94164_2.sav", game)?.second)
        assertNull(definition.stateSlot("SCUS-94165_2.sav", game))
        assertNull(definition.stateSlot("SCUS-94163_2.sav", first.copy(game = first.game.copy(identity = null))))
    }

    @Test
    fun aCardWithAnyDiscsIdIsTheGames() {
        val game = DiscSets.join(listOf(first, second)).single()
        val snapshot = snapshot(entry("memcards/ff7.mcd"))
        val located = SaveLocator.locate(listOf(game), snapshot) { listOf("SCUS-94164") }
        assertEquals(listOf("memcards/ff7.mcd"), located[first.game.path])
    }

    /** RetroArch without a playlist gives each disc a save file; the one written last has the player's progress. */
    @Test
    fun theDiscPlayedLastNamesTheSave() {
        val game = DiscSets.join(listOf(first, second)).single()
        val one = "s/Final Fantasy VII (USA) (Disc 1).srm"
        val two = "s/Final Fantasy VII (USA) (Disc 2).srm"

        fun played(vararg entries: Pair<String, Long>) =
            SaveLocator
                .byPlayedDisc(
                    game,
                    snapshot(
                        *entries
                            .map { (path, at) ->
                                entry(path, mtime = at)
                            }.toTypedArray(),
                    ),
                    "s",
                ).contentPath
        assertEquals(second.game.path, played(one to 5, two to 9))
        assertEquals(first.game.path, played(one to 9, two to 5))
        assertEquals(first.game.path, played())
        assertEquals(first, SaveLocator.byPlayedDisc(first, snapshot(), "s"))
    }

    @Test
    fun aNewCardGetsTheTitleDuckStationWouldUse() {
        assertEquals("Final Fantasy VII (USA).cue", CardTitles.guessFor(second))
        val single = target("/g/Crash Bandicoot (USA).chd", 1, "SCUS-94900", "SCUS-94900", "psx")
        assertEquals("Crash Bandicoot (USA).cue", CardTitles.guessFor(single))
        assertNull(CardTitles.guessFor(target("/g/crash.chd", 1, "SCUS-94900", "SCUS-94900", "psx")))
        assertNull(CardTitles.guessFor(target("/g/ff7 (Disc 1).chd", 1, "SCUS-94163", "SCUS-94163", "psx")))
    }

    @Test
    fun aDiscWithoutAnIdStillBelongsToItsSet() {
        val unread = second.copy(game = second.game.copy(identity = null))
        val blank = third.copy(game = third.game.copy(identity = third.game.identity?.copy(titleId = "")))
        val joined = DiscSets.join(listOf(first, unread, blank)).single()
        assertEquals(listOf("SCUS-94163"), joined.discIds)
        assertEquals(3, joined.paths.size)
        val none = DiscSets.join(listOf(unread, blank)).single()
        assertNull(CardTitles.contentPathFor(none, { listOf("SCUS-94163") }, listOf("memcards/ff7_1.mcd")))
    }
}
