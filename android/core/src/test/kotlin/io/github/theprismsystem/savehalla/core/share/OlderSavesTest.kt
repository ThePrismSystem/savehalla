package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.sync.SafetyCopy
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class OlderSavesTest {
    private val records =
        SyncRecords(
            mapOf(
                GameKey(EDEN, KART) to GameRecord(1, saveFolders = setOf("/data/eden/nand")),
                GameKey(PEANUTS, KART) to
                    GameRecord(
                        1,
                        savePlaces = listOf("/sd/switch/01/userdata.dat"),
                        states = mapOf("s" to StateRecord(1, "sha", folder = "/sd/states"), "t" to StateRecord(1, "t")),
                    ),
                GameKey("org.other", "/g/Other.xci") to GameRecord(2),
            ),
        )
    private val same = SameSaves().with(KART, true)
    private val settings = Settings(deviceName = "Thor", watched = setOf(EDEN, PEANUTS))

    private fun copy(
        name: String,
        root: String,
        path: String,
        moved: Map<String, String> = emptyMap(),
    ) = SafetyCopy(File(name), 1, root, listOf(path), moved)

    @Test
    fun aGameKeptTheSameHasTheSlotsOfItsEmulators() {
        fun slots(of: Settings) = of.olderSlots("0123456789", KART, EDEN, records)
        val own = listOf("Thor (01234567)", "Thor (01234567) $EDEN", "Thor", "autosave")
        assertEquals(own, slots(settings))
        assertEquals(own + "Thor (01234567) $PEANUTS", slots(settings.copy(sameSaves = same)))
    }

    @Test
    fun aCopyGoesBackToTheEmulatorItIsFrom() {
        val eden = copy("a", "/data/eden", "nand/user/userdata.dat")
        val peanuts = copy("b", "/data/peanuts", "info.txt", mapOf("userdata.dat" to "/sd/switch/01/userdata.dat"))
        val state = copy("c", "/sd", "states/1.state")
        val unknown = copy("d", "/old/place", "userdata.dat")
        val all = listOf(eden, peanuts, state, unknown)
        assertEquals(
            mapOf(eden to EDEN, peanuts to PEANUTS, state to PEANUTS, unknown to EDEN),
            all.restorable(KART, EDEN, records, settings.copy(sameSaves = same)),
        )
        assertEquals(mapOf(eden to EDEN, unknown to EDEN), all.restorable(KART, EDEN, records, settings))
        assertEquals(setOf(peanuts, state, unknown), all.restorable(KART, PEANUTS, records, settings).keys)
        // Peanuts is turned off, so Eden wouldn't get its save.
        val edenOnly = settings.copy(sameSaves = same, watched = setOf(EDEN))
        assertEquals(mapOf(eden to EDEN, unknown to EDEN), all.restorable(KART, EDEN, records, edenOnly))
    }

    private companion object {
        const val KART = "/g/Kart.xci"
        const val EDEN = "org.eden"
        const val PEANUTS = "org.peanuts"
    }
}
