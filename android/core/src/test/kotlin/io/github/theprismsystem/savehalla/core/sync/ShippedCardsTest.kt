package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Memory cards and GCI folders, with the definitions as they ship. */
class ShippedCardsTest : ShippedSyncFixture() {
    /** The card came from NetherSX2, which calls it Mcd001.ps2. Android's storage takes the two names for one. */
    private fun armsx2WithACard(vararg files: String) {
        game("Ratchet.iso", GameIdentity("ps2", "SCUS-97199", "SCUS-97199", "SCUS-97199", 0), id = 20)
        val global = "{&quot;memoryCardSlot1Filename&quot;:&quot;mcd001.ps2&quot;}"
        prefs(ARMSX2, text("config.global", global), "ARMSX2")
        files.forEach {
            put("${data(ARMSX2)}/memcards/$it")
            cards["memcards/$it"] = listOf("SCUS-97199")
        }
    }

    @Test
    fun aCardInAnotherLetterCaseGoesByTheNameItHas() {
        armsx2WithACard("Mcd001.ps2")
        val request = collected(ARMSX2)
        assertEquals("Mcd001.ps2", request.options["Slot1_Filename"])
        assertContains(request.listing, "memcards/Mcd001.ps2")
    }

    @Test
    fun aPullGoesToTheCardInAnotherLetterCase() {
        armsx2WithACard("Mcd001.ps2")
        game("Jak.iso", GameIdentity("ps2", "SCUS-97124", "SCUS-97124", "SCUS-97124", 0), id = 21)
        settings.update { it.copy(watched = setOf(ARMSX2), mode = SyncMode.TWO_WAY) }
        remoteSaves =
            listOf(RommSave(5, "s", "autosave", "2026-12-23T10:00:00", "theirs", 21, "pcsx2_standalone", "dev-2"))
        sync(definitions, forPackage = ARMSX2, twoWay = twoWay())
        assertEquals(setOf<String?>("Mcd001.ps2"), restored.map { it.collect.options["Slot1_Filename"] }.toSet())
    }

    @Test
    fun aCardWithTheVeryNameOfTheSettingWins() {
        armsx2WithACard("Mcd001.ps2", "mcd001.ps2")
        assertEquals("mcd001.ps2", collected(ARMSX2).options["Slot1_Filename"])
    }

    /** A card can be a folder, of which only the files are listed. */
    @Test
    fun aFolderCardInAnotherLetterCaseGoesByTheNameItHas() {
        armsx2WithACard()
        put("${data(ARMSX2)}/memcards/Mcd001.ps2/BASCUS-97199RATCHET/icon.sys")
        assertEquals("Mcd001.ps2", collected(ARMSX2).options["Slot1_Filename"])
    }

    @Test
    fun theSaveOfAnotherMakersGameIsHiddenFromSigil() {
        val dolphin = "org.dolphinemu.dolphinemu"
        val root = data(dolphin)
        val id = GameIdentity("gamecube", "GMSE", "GMSE", "GMSE", 0, maker = "01")
        game("Sunshine.iso", id, slug = "ngc")
        put("$root/Config/Dolphin.ini", "[Core]\nSlotA = 8\n")
        put("$root/GC/USA/Card A/01-GMSE-super_mario_sunshine.gci")
        put("$root/GC/USA/Card A/04-GMSE-super_mario_sunshine.gci", "eclipse")
        put("$root/GC/USA/Card A/8P-GALE-Melee.gci", "melee")
        put("$root/StateSaves/GMSE04.s01", "eclipse")
        val listing = collected(dolphin).listing
        assertContains(listing, "GC/USA/Card A/01-GMSE-super_mario_sunshine.gci")
        assertContains(listing, "GC/USA/Card A/8P-GALE-Melee.gci")
        assertFalse("GC/USA/Card A/04-GMSE-super_mario_sunshine.gci" in listing)
        assertEquals(emptyList(), states)
    }

    /** A settings file edited by hand can give one game a GCI folder. */
    @Test
    fun aDolphinGameUsesTheGciFolderItsOwnSettingsName() {
        val dolphin = "org.dolphinemu.dolphinemu"
        val root = data(dolphin)
        game("Melee.iso", GameIdentity("gamecube", "GALE", "GALE", "GALE", 0, maker = "01"), slug = "ngc")
        put("$root/Config/Dolphin.ini", "[Core]\nSlotA = 1\n")
        put("$root/GC/USA/Card A/01-GALE-old.gci", "old")
        put("$SHARED/Mod/01-GALE-mod.gci", "mod")
        put(
            "$root/GameSettings/GALE01.ini",
            "[Main.Core]\nSlotA = 8\nGCIFolderAPathOverride = $SHARED/Mod\n",
        )
        val request = collected(dolphin)
        assertEquals("8", request.options["SlotA"])
        assertEquals("$SHARED/Mod", request.redirects["GC/USA/Card A"])
        val saves = request.listing.filter { it.endsWith(".gci") && it.startsWith("GC/USA/Card A/") }
        assertEquals(listOf("GC/USA/Card A/01-GALE-mod.gci"), saves)
    }

    private companion object {
        const val ARMSX2 = "com.armsx2"
    }
}
