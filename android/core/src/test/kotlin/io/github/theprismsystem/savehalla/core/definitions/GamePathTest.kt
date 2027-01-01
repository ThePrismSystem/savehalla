package io.github.theprismsystem.savehalla.core.definitions

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class GamePathTest {
    private val save = GamePath("/data/saves/{title_id}/user/{title_id}.format")

    @Test
    fun aGameGivesItsPath() {
        val path = save.of(mapOf(GamePart.TITLE_ID to "0004000000033500"))
        assertEquals("/data/saves/0004000000033500/user/0004000000033500.format", path)
        assertNull(save.of(mapOf(GamePart.SERIAL to "CTR-P-AQEE")))
    }

    @Test
    fun aPathGivesItsGame() {
        val split = GamePath("title/{high}/{low}/data")
        assertEquals(
            mapOf(GamePart.HIGH to "00040000", GamePart.LOW to "00033500"),
            split.match("title/00040000/00033500/data"),
        )
        assertNull(split.match("title/00040000/00033500/content"))
        assertNull(split.match("title/00040000/00033500.format/data"))
        assertEquals(emptyMap(), GamePath("a+b").match("a+b"))
        assertNull(GamePath("a+b").match("aab"))
    }

    @Test
    fun aRepeatedPartMustAgree() {
        assertEquals(mapOf(GamePart.TITLE_ID to "1"), save.match("/data/saves/1/user/1.format"))
        assertNull(save.match("/data/saves/1/user/2.format"))
    }

    @Test
    fun aPartStaysInItsFolder() {
        assertNull(GamePath("saves/{stem}.srm").match("saves/other/Game.srm"))
        // A value with a slash, or one that names a folder above, would lead out of the emulator's folder.
        assertNull(GamePath("saves/{stem}").of(mapOf(GamePart.STEM to "../Game")))
        assertNull(GamePath("saves/{stem}").of(mapOf(GamePart.STEM to "..")))
        assertNull(GamePath("saves/{stem}").of(mapOf(GamePart.STEM to "")))
        // A save ID can be a path of its own, as 3DS ones are.
        val split = GamePath("title/{save_id}/data")
        assertEquals("title/00040000/00033500/data", split.of(mapOf(GamePart.SAVE_ID to "00040000/00033500")))
        assertEquals(mapOf(GamePart.SAVE_ID to "00040000/00033500"), split.match("title/00040000/00033500/data"))
        assertNull(split.of(mapOf(GamePart.SAVE_ID to "00040000/../x")))
    }

    @Test
    fun aPathForTwoGamesGivesNone() {
        val path = GamePath("{stem}-{serial}.sav")
        assertEquals(mapOf(GamePart.STEM to "Game", GamePart.SERIAL to "1"), path.match("Game-1.sav"))
        assertNull(path.match("Game-1-2.sav"))
    }

    @Test
    fun theFixedPartEndsBeforeTheFirstGame() {
        assertEquals("/data/saves", save.fixed)
        assertEquals("/data/saves", GamePath("/data/saves/x{stem}.srm").fixed)
        assertEquals("", GamePath("{stem}/a").fixed)
        assertEquals("/data/saves", GamePath("/data/saves").fixed)
    }

    @Test
    fun aTitleIdGivesItsParts() {
        val parts = partsOf("0004000000055D00")
        assertEquals("extdata/0000055D", GamePath("extdata/{extdata_id}").of(parts))
        assertEquals("00040000/00055d00", GamePath("{high}/{low}").of(parts))
        assertEquals(mapOf(GamePart.TITLE_ID to "4D5307E6"), partsOf("4D5307E6"))
        // The update of a game would give the extra data of the game.
        assertEquals(null, partsOf("0004000E00055D00")[GamePart.EXTDATA_ID])
    }

    @Test
    fun anUnknownPartFails() {
        assertFailsWith<IllegalArgumentException> { GamePath("saves/{title}") }
    }
}
