package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import kotlin.test.Test
import kotlin.test.assertEquals

class OneFilePerRomTest {
    private fun target(
        path: String,
        by: MatchedBy = MatchedBy.HASH,
        romId: Int = 1,
    ): GameTarget = gshe.copy(game = gshe.game.copy(path = path), romId = romId, matchedBy = by)

    private fun settle(vararg files: Pair<GameTarget, Set<String>>): OneFilePerRom.Settled {
        val found = files.toMap()
        return OneFilePerRom.settle(files.map { it.first }, found::getValue)
    }

    @Test
    fun filesOfDifferentRomsAllSync() {
        assertEquals(OneFilePerRom.Settled(), settle(target("/a") to setOf("a"), target("/b", romId = 2) to setOf("b")))
    }

    @Test
    fun discsThatShareTheirSavesAllSync() {
        assertEquals(
            OneFilePerRom.Settled(),
            settle(target("/disc1") to setOf("card"), target("/disc2", MatchedBy.TITLE) to setOf("card")),
        )
    }

    @Test
    fun surestMatchSyncsAndOthersWithSavesAreAskedAbout() {
        assertEquals(
            OneFilePerRom.Settled(setOf("/hack", "/plain"), listOf("/hack")),
            settle(
                target("/hack", MatchedBy.TITLE) to setOf("hack.sav"),
                target("/plain", MatchedBy.ID) to emptySet(),
                target("/game", MatchedBy.HASH) to setOf("game.sav"),
            ),
        )
    }

    @Test
    fun surestMatchSyncsBeforeItHasASave() {
        // Its save may be in RomM, and the hack's must not be uploaded over it.
        assertEquals(
            OneFilePerRom.Settled(setOf("/hack"), listOf("/hack")),
            settle(target("/hack", MatchedBy.TITLE) to setOf("hack.sav"), target("/game") to emptySet()),
        )
    }

    @Test
    fun betweenEqualsTheOnlyOneWithSavesSyncs() {
        assertEquals(
            OneFilePerRom.Settled(setOf("/a"), byAbsence = setOf("/b")),
            settle(target("/a") to emptySet(), target("/b") to setOf("b")),
        )
        assertEquals(OneFilePerRom.Settled(setOf("/b")), settle(target("/b") to emptySet(), target("/a") to emptySet()))
    }

    @Test
    fun equalsWithSavesOfTheirOwnWaitForThePlayer() {
        assertEquals(
            OneFilePerRom.Settled(setOf("/a", "/b"), listOf("/a", "/b")),
            settle(target("/a") to setOf("a"), target("/b") to setOf("b")),
        )
    }
}
