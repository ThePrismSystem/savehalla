package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PackedSavesTest {
    private fun game(
        id: String,
        saveId: String = id,
    ) = GameIdentity("x", id, saveId, id, 0)

    private fun among(
        template: String,
        game: GameIdentity,
        vararg files: String,
    ) = PackedSaves(listOf(template)).of(game).among(files.toList())

    @Test
    fun aGameHasOnlyTheFilesWithItsWholeName() {
        assertEquals(
            listOf("cdata/celeste.p8d.txt"),
            among(
                "cdata/{title_id}.p8d.txt",
                game("celeste"),
                "cdata/celeste2.p8d.txt",
                "cdata/my_celeste.p8d.txt",
                "cdata/celeste.p8d.txt.bak",
                "cdata/old/celeste.p8d.txt",
                "cdata/celeste.p8d.txt",
            ),
        )
        assertEquals(
            listOf("monkey.000", "monkey.s01"),
            among(
                "{title_id}.*",
                game("monkey"),
                "monkey.s01",
                "monkey-1.s01",
                "monkey2.s01",
                "monkey.000",
                "a/monkey.1",
            ),
        )
    }

    @Test
    fun aStarIsTheRestOfAFoldersName() {
        val packed = PackedSaves(listOf("mc0/{save_id}*/", "mc1/{save_id}*/"))
        val files = packed.of(game("SLUS-20152", "BASLUS-20152"))
        assertEquals("mc0/BASLUS-20152AC04/SYS", files.nameOf("mc0/BASLUS-20152AC04/SYS"))
        assertEquals("mc0/BASLUS-20152AC04", files.folderOf("mc0/BASLUS-20152AC04/SYS"))
        assertEquals("mc1/BASLUS-20152/a/b", files.nameOf("MC1/BASLUS-20152/a/b"))
        listOf("mc0/BASLUS-20999/SYS", "mc0/BASLUS-20152", "mc2/BASLUS-20152/SYS", "mc0/BASLUS-20152/../x").forEach {
            assertFalse(files.holds(it), it)
        }
        assertEquals(listOf("mc0", "mc1"), packed.folders)
    }

    @Test
    fun theFilesOfAllGamesAreKnownWithoutTheGames() {
        val packed = PackedSaves(listOf("{title_id}.*"))
        assertEquals(emptyList(), packed.folders)
        assertTrue(packed.ofAny.holds("monkey.s01"))
        assertFalse(packed.ofAny.holds("timestamps"))
    }

    @Test
    fun aUnitCanCallTheGameByOneNameForAllDevices() {
        val packed = PackedSaves(listOf("{title_id}.*"), unitId = "game")
        assertEquals("game.s01", packed.of(game("monkey-cd")).nameOf("monkey-cd.s01"))
        assertEquals("monkey-1.s01", packed.of(game("monkey-1")).pathOf("game.s01"))
        assertEquals(null, packed.of(game("monkey-1")).pathOf("monkey-cd.s01"))
        assertEquals(null, packed.of(game("monkey-1")).pathOf("../game.s01"))
    }

    @Test
    fun aGameWhoseIdIsNoFileNameHasNoFiles() {
        assertEquals(emptyList(), among("{title_id}.*", game("../x"), "../x.s01"))
        assertEquals(emptyList(), among("{title_id}.*", game(""), ".s01"))
    }
}
