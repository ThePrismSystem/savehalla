package io.github.theprismsystem.savehalla.core.definitions

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which files are states, for the places that an emulator can keep them in. */
class StatePlacesTest {
    private fun rule(folder: String) = StateRule(folder, "^(?<id>.+)_(?<slot>\\d)\\.state$", IdForm.CONTENT_STEM)

    @Test
    fun aFolderOfStatesHoldsAnyFile() {
        assertTrue(rule("states").holds("states/Sonic_1.state", null))
        assertTrue(rule("states").holds("states/a/thumbnail.png", "saves"))
        assertFalse(rule("states").holds("saves/Sonic_1.state", null))
    }

    @Test
    fun aFolderWithSavesTooHoldsOnlyFilesNamedLikeStates() {
        assertTrue(rule("saves").holds("saves/Sonic_1.state", "saves"))
        assertFalse(rule("saves").holds("saves/Sonic.srm", "saves"))
    }

    @Test
    fun theSaveRootHoldsOnlyFilesNamedLikeStates() {
        assertTrue(rule("").holds("Sonic_1.state", null))
        assertFalse(rule("").holds("MK-51000_vmu_save_A1.bin", null))
        assertFalse(rule("").holds("other/Sonic_1.state", null))
    }
}
