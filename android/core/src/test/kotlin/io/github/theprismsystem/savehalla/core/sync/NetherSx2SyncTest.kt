package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.netherSx2Cache
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class NetherSx2SyncTest : ShippedSyncFixture() {
    private val nether = "xyz.aethersx2.android"

    private fun slot1(): String? {
        game("Odin.iso", GameIdentity("ps2", "SLUS-21577", "SLUS-21577", "SLUS-21577", 0))
        prefs(nether, text("MemoryCards/Slot1_Filename", "Mine.ps2"))
        put("${data(nether)}/memcards/Mine.ps2")
        put("${data(nether)}/memcards/Odin.ps2")
        cards["memcards/Mine.ps2"] = listOf("SLUS-21577")
        cards["memcards/Odin.ps2"] = listOf("SLUS-21577")
        return collected(nether).options["Slot1_Filename"]
    }

    @Test
    fun playsTheCardItsPreferencesName() = assertEquals("Mine.ps2", slot1())

    @Test
    fun aGamesOwnCardIsFoundByTheCrcInTheGameList() {
        ownSettings()
        val cache = File(at("/data/data/$nether/cache/gamelist.cache")).apply { parentFile.mkdirs() }
        cache.writeBytes(netherSx2Cache("SLUS-21577" to 0x43598BF3))
        assertEquals("Odin.ps2", slot1())
    }

    @Test
    fun withoutTheGameListACrcSaysNothingOfTheGame() {
        ownSettings()
        assertEquals("Mine.ps2", slot1())
    }

    private fun ownSettings() =
        put("${data(nether)}/gamesettings/43598BF3.ini", "[MemoryCards]\nSlot1_Filename = Odin.ps2\n")
}
