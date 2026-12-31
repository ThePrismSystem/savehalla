package io.github.theprismsystem.savehalla.core.definitions

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayedSwitchGamesTest {
    private val eden = DefinitionLoader.loadAll().single { it.id == "eden" }

    @Test
    fun onlyAGamesOwnFolderTellsThatItCannotBePlayed() {
        val user = "nand/user/save/0000000000000000/0400C3BFC351B7667E9C994B6E7CC915"
        assertFalse(eden.isUnplayable("$user/01004D300C5AE000/file0"))
        assertTrue(eden.isUnplayable("$user/0400486024DEC000/file0"))
        assertTrue(eden.isUnplayable("saves/0400486024DEC000_device/file0"))
        assertFalse(eden.copy(unplayable = emptyList()).isUnplayable("saves/0400486024DEC000/file0"))
    }
}
