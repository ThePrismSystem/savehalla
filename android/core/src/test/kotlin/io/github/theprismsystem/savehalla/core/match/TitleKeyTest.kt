package io.github.theprismsystem.savehalla.core.match

import kotlin.test.Test
import kotlin.test.assertEquals

class TitleKeyTest {
    @Test
    fun dropsTagsExtensionPunctuationAndALeadingThe() {
        assertEquals(
            "legendofzeldaocarinaoftime",
            TitleKey.of("The Legend of Zelda - Ocarina of Time (USA) (Rev 1).z64"),
        )
    }

    @Test
    fun anArticleMovedToTheEndIsDroppedToo() {
        assertEquals("legendofzeldaocarinaoftime", TitleKey.of("Legend of Zelda, The - Ocarina of Time (USA).z64"))
    }

    @Test
    fun ampersandReadsAsAnd() {
        assertEquals("ratchetandclank", TitleKey.of("Ratchet & Clank [!].iso"))
    }

    @Test
    fun displayNamesWithoutAnExtensionKeepTheirEnd() {
        assertEquals("drmario", TitleKey.of("Dr. Mario"))
        assertEquals("gamevol2", TitleKey.of("Game Vol.2"))
    }

    @Test
    fun lettersOutsideLatinStay() {
        assertEquals("ゼルダの伝説", TitleKey.of("ゼルダの伝説 (Japan).nds"))
    }

    @Test
    fun regionsComeFromBracketedLists() {
        assertEquals(setOf("usa", "europe"), TitleKey.regions("Mario Kart (USA, Europe).iso"))
        assertEquals(emptySet(), TitleKey.regions("Game (Rev 1).iso"))
    }

    @Test
    fun accentsAreIgnored() {
        assertEquals(TitleKey.of("Pokemon Emerald (USA).gba"), TitleKey.of("Pokémon Emerald (USA).gba"))
    }

    @Test
    fun aReleaseNameIsReadAsItsTitle() {
        assertEquals(
            "tomodachilifelivingthedream",
            TitleKey.ofRelease("sxs-tomodachi_life_living_the_dream_v262144.nsp"),
        )
        assertEquals("kirbyandtheforgottenland", TitleKey.ofRelease("v-kirby_and_the_forgotten_land_v65536.nsp"))
        assertEquals(
            TitleKey.of("The Legend of Zelda Tears of the Kingdom.xci"),
            TitleKey.ofRelease("sxs-the_legend_of_zelda_tears_of_the_kingdom_v655360.nsp"),
        )
        // Any other name stays as it is.
        assertEquals("spiderman", TitleKey.ofRelease("Spider-Man [v65536].nsp"))
        assertEquals("fzero99", TitleKey.ofRelease("F-Zero 99.nsp"))
    }
}
