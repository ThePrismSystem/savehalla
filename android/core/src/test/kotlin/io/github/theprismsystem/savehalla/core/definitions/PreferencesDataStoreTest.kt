package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The fixture was written by the official protobuf library with DataStore's schema. */
class PreferencesDataStoreTest {
    private val file =
        File(checkNotNull(javaClass.getResource("/fixtures/emucorex/files/datastore/settings.preferences_pb")).toURI())
    private val text = PreferencesDataStore.decode(file.path, file.readBytes())

    @Test
    fun eachTypeIsRead() {
        val read = PreferencesDataStore.read(text)
        assertEquals(listOf("Shared.ps2"), read["memory_card_slot_1"])
        assertEquals(listOf("true"), read["auto_save_enabled"])
        assertEquals(listOf("-1"), read["theme_mode"])
        assertEquals(listOf((1L shl 40).toString()), read["last"])
        assertEquals(listOf("/a", "/b"), read["hidden_game_paths"])
        listOf("font", "ratio", "blob").forEach { assertEquals(emptyList(), read[it], it) }
    }

    @Test
    fun aLongValueWithOtherLettersComesThroughWhole() {
        val folder = PreferencesDataStore.read(text).getValue("emulator_data_path").single()
        assertEquals("/storage/emulated/0/Emulation/ééé/" + "long folder name ".repeat(9) + "end", folder)
    }

    @Test
    fun aDamagedFileIsReportedAndNotTakenForOneWithoutSettings() {
        val damaged =
            listOf(
                text.dropLast(1),
                "\u000a",
                "\u000b",
                "\u000a" + "\u00ff".repeat(10),
                "\u0008" + "\u0080".repeat(10),
            )
        damaged.forEach { assertFailsWith<IOException> { PreferencesDataStore.read(it) } }
        assertEquals(emptyMap(), PreferencesDataStore.read(""))
    }

    @Test
    fun aSettingWithoutANameOrValueIsEmpty() {
        assertEquals(mapOf("" to emptyList()), PreferencesDataStore.read("\u000a\u0000"))
        assertEquals(mapOf("a" to emptyList()), PreferencesDataStore.read("\u000a\u0005\u000a\u0001a\u0012\u0000"))
        val no = "\u000a\u0007\u000a\u0001a\u0012\u0002\u0008\u0000"
        assertEquals(mapOf("a" to listOf("false")), PreferencesDataStore.read(no))
    }

    @Test
    fun aFieldOfAnUnknownKindIsReported() {
        // The low three bits say how long the field is. Kinds 3 and 4 are old, and 6 and 7 aren't used.
        listOf(3, 4, 6, 7).forEach { kind ->
            val field = (8 + kind).toChar() + "\u0000".repeat(8)
            assertFailsWith<IOException>("$kind") { PreferencesDataStore.read(field) }
        }
        assertFailsWith<IOException> { PreferencesDataStore.read("\u000a" + "\u00ff".repeat(9) + "\u0001") }
        // A number of a kind that DataStore doesn't have yet.
        assertEquals(
            mapOf("a" to emptyList()),
            PreferencesDataStore.read("\u000a\u0007\u000a\u0001a\u0012\u0002\u0048\u0001"),
        )
        assertEquals(
            mapOf("a" to emptyList()),
            PreferencesDataStore.read("\u000a\u0007\u000a\u0001a\u0012\u0002\u0000\u0001"),
        )
    }

    @Test
    fun aGameWithoutSettingsOfItsOwnChangesNothing() {
        val game = GameIdentity("ps2", "SLUS-20152", "SLUS-20152", "SLUS-20152", 0)
        val all = DefinitionLoader.loadAll()
        val own = mapOf(game.titleId to """{"memoryCardSlot1":"A.ps2"}""")
        assertEquals(mapOf("Slot1_Filename" to "A.ps2"), all.single { it.id == "emucorex" }.preferredOptions(own, game))
        assertEquals(emptyMap(), all.single { it.id == "emucorex" }.preferredOptions(emptyMap(), game))
        assertEquals(emptyMap(), all.single { it.id == "nethersx2" }.preferredOptions(own, game))
    }

    @Test
    fun aGamesSettingsAreFoundInOneWayAndOddListsHoldNone() {
        val list = SettingsList("games", "id")
        assertFailsWith<IllegalArgumentException> { GamePreferences("f", emptyMap()) }
        assertFailsWith<IllegalArgumentException> { GamePreferences("f", emptyMap(), keyPrefix = "a", list = list) }
        listOf("[]", "{}", """{"games":1}""", """{"games":[1,{}]}""").forEach {
            assertEquals(emptyMap(), GamePreferences("f", emptyMap(), list = list).read(it), it)
        }
    }

    @Test
    fun aListInADataStoreIsReadAndABlankOneHoldsNothing() {
        val setting = Setting("f", SettingFormat.DATASTORE_LIST, key = "a")
        assertEquals(2, Setting("f", SettingFormat.DATASTORE_LIST, key = "game_paths").values(text).size)
        assertEquals(emptyList(), setting.values("\u000a\u0008\u000a\u0001a\u0012\u0003\u002a\u0001 "))
        assertEquals(emptyList(), setting.values(text))
    }

    @Test
    fun otherFilesStayTextInUtf8() =
        assertEquals("é", PreferencesDataStore.decode("/a/settings.xml", "é".toByteArray()))
}
