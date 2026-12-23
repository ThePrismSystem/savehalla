package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlin.test.Test
import kotlin.test.assertEquals

class StemIdentityTest {
    private fun target(identity: GameIdentity?) =
        GameTarget(LocalGame("/g/Quest (USA).gba", 1, 1, "gba", identity, null), 9, "/g/Quest (USA).gba")

    @Test
    fun gameSigilCantIdentifyGoesByItsFileName() =
        assertEquals(
            GameIdentity("gba", "Quest (USA)", "Quest (USA)", "Quest (USA)", 0),
            target(null).withStemIdentity("gba").game.identity,
        )

    @Test
    fun identifiedGameKeepsItsIdentity() {
        val quest = GameIdentity("gba", "AGBQUEST", "AGBQUEST", "AGBQUEST", 0)
        assertEquals(quest, target(quest).withStemIdentity("gba").game.identity)
    }
}
