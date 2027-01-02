package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Memory cards and GCI folders, with the definitions as they ship. */
class ShippedCardsTest : ShippedSyncFixture() {
    /** Android's shared storage takes two names that differ only in letter case for one. */
    private var folds = true
    override val access get() = if (folds) FoldingAccess(super.access) else super.access

    /** An emulator of PlayStation 2 games, whose setting for slot 1 names [card]. */
    private class Ps2(
        val pkg: String,
        val set: ShippedCardsTest.(card: String) -> Unit,
    )

    private val ps2 =
        listOf(
            Ps2(ARMSX2) {
                val global = "{&quot;memoryCardSlot1Filename&quot;:&quot;$it&quot;}"
                prefs(ARMSX2, text("config.global", global), "ARMSX2")
            },
            Ps2(NETHERSX2) { prefs(NETHERSX2, text("MemoryCards/Slot1_Filename", it)) },
            Ps2(EMUCOREX) { card ->
                val key = "memory_card_slot_1".let { byteArrayOf(10, it.length.toByte()) + it.toByteArray() }
                val text = byteArrayOf(42, card.length.toByte()) + card.toByteArray()
                val value = byteArrayOf(18, text.size.toByte()) + text
                val entry = key + value
                val file = File(at("/data/data/$EMUCOREX/files/datastore/settings.preferences_pb"))
                file.apply { parentFile.mkdirs() }.writeBytes(byteArrayOf(10, entry.size.toByte()) + entry)
            },
        )

    private fun card(
        pkg: String,
        name: String,
    ) {
        game("Ratchet.iso", GameIdentity("ps2", "SCUS-97199", "SCUS-97199", "SCUS-97199", 0), id = 20)
        put("${data(pkg)}/memcards/$name")
        cards["memcards/$name"] = listOf("SCUS-97199")
    }

    /** The card in slot 1 that sigil gets for a pull of a game without a save, and whether sigil sees that card. */
    private fun pulledTo(pkg: String): Pair<String?, Boolean> {
        game("Jak.iso", GameIdentity("ps2", "SCUS-97124", "SCUS-97124", "SCUS-97124", 0), id = 21)
        settings.update { it.copy(watched = setOf(pkg), mode = SyncMode.TWO_WAY) }
        remoteSaves =
            listOf(RommSave(5, "s", "autosave", "2026-12-23T10:00:00", "theirs", 21, "pcsx2_standalone", "dev-2"))
        restored.clear()
        sync(definitions, forPackage = pkg, twoWay = twoWay())
        val request = restored.map { it.collect }.first { it.game.titleId == "SCUS-97124" }
        val card = request.options["Slot1_Filename"]
        return card to ("memcards/$card" in request.listing)
    }

    @Test
    fun aPullGoesToTheCardTheEmulatorUses() {
        for (emulator in ps2) {
            for (ending in listOf("ps2", "bin", "mc2")) {
                card(emulator.pkg, "Card.$ending")
                // An older copy has the very name of the setting, in a folder that the emulator passes over.
                put("${data(emulator.pkg)}/memcards/old/card.$ending", "copy")
                emulator.set(this, "card.$ending")
                assertEquals("Card.$ending" to true, pulledTo(emulator.pkg), emulator.pkg)
                File(at(data(emulator.pkg))).deleteRecursively()
            }
        }
    }

    /** In an app's private folder, the emulator makes a card of its own beside the other one. */
    @Test
    fun whereLetterCaseCountsTheOtherCardIsLeftAlone() {
        folds = false
        for (emulator in ps2) {
            card(emulator.pkg, "Card.ps2")
            emulator.set(this, "card.ps2")
            assertEquals("card.ps2" to false, pulledTo(emulator.pkg), emulator.pkg)
        }
    }

    @Test
    fun aCardWithTheVeryNameOfTheSettingWins() {
        folds = false
        for (emulator in ps2) {
            card(emulator.pkg, "Card.ps2")
            card(emulator.pkg, "card.ps2")
            emulator.set(this, "card.ps2")
            assertEquals("card.ps2" to true, pulledTo(emulator.pkg), emulator.pkg)
        }
    }

    @Test
    fun aCardThatIsNotThereYetKeepsTheNameOfTheSetting() {
        ps2.first().set(this, "card.ps2")
        card(ARMSX2, "Other.ps2")
        assertEquals("card.ps2" to false, pulledTo(ARMSX2))
    }

    /** A card can be a folder, of which only the files are listed. */
    @Test
    fun aFolderCardInAnotherLetterCaseGoesByTheNameItHas() {
        ps2.first().set(this, "mcd001.ps2")
        game("Ratchet.iso", GameIdentity("ps2", "SCUS-97199", "SCUS-97199", "SCUS-97199", 0), id = 20)
        put("${data(ARMSX2)}/memcards/Mcd001.ps2/BASCUS-97199RATCHET/icon.sys")
        assertEquals("Mcd001.ps2", collected(ARMSX2).options["Slot1_Filename"])
    }

    /** Without a setting, sigil goes by the name that PCSX2 gives its first card. */
    @Test
    fun theDefaultCardInAnotherLetterCaseIsFound() {
        card(NETHERSX2, "mcd001.ps2")
        assertContains(listOf("mcd001.ps2", null), collected(NETHERSX2).options["Slot1_Filename"])
        val request = requests.single()
        assertContains(request.listing, "memcards/${request.options["Slot1_Filename"] ?: "Mcd001.ps2"}")
    }

    /** ARMSX1 and DuckStation's shared card have fixed names, and the player can have copied a card in. */
    @Test
    fun aCardWithAFixedNameIsFoundInAnotherLetterCase() {
        val psx = GameIdentity("psx", "SCUS-94163", "SCUS-94163", "SCUS-94163", 0)
        val armsx1 = "com.nanodata.armsx"
        game("FF7.chd", psx)
        put("${data(armsx1)}/psxlab/cards/Card1.mcd")
        cards["psxlab/cards/Card1.mcd"] = listOf("SCUS-94163")
        val found = collected(armsx1).listing
        assertContains(found, "psxlab/cards/card1.mcd")
        assertFalse("psxlab/cards/Card1.mcd" in found)
        folds = false
        stores.records.update { SyncRecords() }
        assertContains(collected(armsx1).listing, "psxlab/cards/Card1.mcd")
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
        const val NETHERSX2 = "xyz.aethersx2.android"
        const val EMUCOREX = "com.sbro.emucorex"
    }

    /** Dolphin makes the folder when the game first saves. */
    @Test
    fun aGciFolderOfAGamesOwnThatIsNotThereYetHasNoSave() {
        val dolphin = "org.dolphinemu.dolphinemu"
        val root = data(dolphin)
        game("Melee.iso", GameIdentity("gamecube", "GALE", "GALE", "GALE", 0, maker = "01"), slug = "ngc")
        put("$root/Config/Dolphin.ini", "[Core]\nSlotA = 8\n")
        put("$root/GC/USA/Card A/01-GALE-old.gci", "old")
        put("$root/GameSettings/GALE01.ini", "[Core]\nGCIFolderAPathOverride = $SHARED/Mod\n")
        val request = collected(dolphin)
        assertEquals("$SHARED/Mod", request.redirects["GC/USA/Card A"])
        assertEquals(emptyList(), request.listing.filter { it.startsWith("GC/USA/Card A/") })
    }
}
