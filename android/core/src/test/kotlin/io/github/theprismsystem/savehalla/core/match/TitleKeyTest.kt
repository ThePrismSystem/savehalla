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
        assertEquals(setOf("usa", "europe"), Regions.inName("Mario Kart (USA, Europe).iso"))
        assertEquals(emptySet(), Regions.inName("Game (Rev 1).iso"))
    }

    @Test
    fun goodToolsCodesAreRegions() {
        assertEquals(setOf("usa"), Regions.inName("Game (U) [!].gba"))
        assertEquals(setOf("japan"), Regions.inName("Game (J).gba"))
        assertEquals(setOf("japan", "usa", "europe"), Regions.inName("Game (JUE).gba"))
        assertEquals(setOf("canada", "china"), Regions.inName("Game (C).gba"))
        assertEquals(setOf("uk"), Regions.inName("Game (UK).gba"))
        assertEquals(setOf("hong kong", "sweden"), Regions.inName("Game (Hong Kong, Sweden).gba"))
    }

    @Test
    fun languagesAndOtherTagsAreNoRegions() {
        listOf("(En,Fr,De,No,Nl)", "(PD)", "(Unl)", "(UNK)", "(Disc A)", "(u)", "(JAP)").forEach {
            assertEquals(emptySet(), Regions.inName("Game $it.gba"), it)
        }
    }

    @Test
    fun rommsRegionsReadAsThoseInNames() {
        assertEquals(setOf("uk", "netherlands"), Regions.ofRomm(listOf("England", "Holland")))
        assertEquals(setOf("poland"), Regions.ofRomm(listOf("Poland", "Unlicensed", "Public Domain", "Unknown")))
    }

    @Test
    fun variantsAreReadFromTheTags() {
        listOf("[Hack]", "(Hack)", "[h1]", "[h2C]", "(hack by Someone)").forEach {
            assertEquals(setOf(Variant.HACK), Variant.inName("Game (USA) $it.gba"), it)
        }
        assertEquals(setOf(Variant.BETA, Variant.PROTO), Variant.inName("Game (Beta 2) (Prototype).gba"))
        assertEquals(setOf(Variant.DEMO), Variant.inName("Game (Demo).gba"))
        listOf("Hack and Slash", "Game [T+Eng]", "Game (Hong Kong)", "Beta Game (USA)", "Game [!]").forEach {
            assertEquals(emptySet(), Variant.inName("$it.gba"), it)
        }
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
