package io.github.theprismsystem.savehalla.core.definitions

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
    fun otherFilesStayTextInUtf8() =
        assertEquals("é", PreferencesDataStore.decode("/a/settings.xml", "é".toByteArray()))
}
