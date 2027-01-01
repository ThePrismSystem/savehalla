package io.github.theprismsystem.savehalla.core.definitions

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.Adler32
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class HarmonyPrefsTest {
    private val folder = "/fixtures/lemuroid/files/harmony_prefs/harmony_options"

    private fun text(name: String): String {
        val file = File(requireNotNull(javaClass.getResource("$folder/$name")).toURI())
        return PreferencesDataStore.decode(file.path, file.readBytes())
    }

    /** A change as Harmony logs it, with the key `core` set to [value], or removed without one. */
    private fun change(
        value: String?,
        clears: Boolean = false,
        version: Int = 126,
        types: (DataOutputStream) -> Unit = {},
    ): String {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        out.writeByte(version)
        out.write(ByteArray(16))
        out.writeBoolean(clears)
        out.writeLong(1)
        types(out)
        out.writeBoolean(true)
        out.writeInt(4)
        out.writeBytes("core")
        if (value == null) {
            out.writeByte(6)
            out.writeByte(1)
        } else {
            out.writeByte(4)
            out.writeInt(value.length)
            out.writeBytes(value)
            out.writeByte(0)
        }
        out.writeBoolean(false)
        out.writeLong(Adler32().apply { update(bytes.toByteArray()) }.value)
        return bytes.toString(Charsets.ISO_8859_1)
    }

    private fun data(value: String) = """{"data":[{"type":"string","key":"core","value":"$value"}]}"""

    @Test
    fun aSettingsFileIsEmptyUntilTheFirstChangesMoveToIt() {
        assertEquals("melonds", HarmonyPrefs.value("", change("melonds"), "core"))
        assertNull(HarmonyPrefs.value("", null, "core"))
    }

    @Test
    fun aLoggedChangeWinsOverTheSettingsFile() {
        val key = "pref_key_core_selection_nds"
        assertEquals("melonds", HarmonyPrefs.value(text("prefs.data"), null, key))
        assertEquals("desmume", HarmonyPrefs.value(text("prefs.data"), text("prefs.transaction.data"), key))
        assertEquals("desmume", HarmonyPrefs.value(null, text("prefs.transaction.data"), key))
        assertNull(HarmonyPrefs.value(text("prefs.data"), text("prefs.transaction.data"), "other"))
    }

    @Test
    fun theLastChangeCounts() {
        assertEquals("b", HarmonyPrefs.value(null, change("a") + change("b"), "core"))
        assertNull(HarmonyPrefs.value(data("a"), change(null), "core"))
        assertNull(HarmonyPrefs.value(data("a"), change("b") + clearing(), "core"))
    }

    /** A change that removes every setting, and sets only another one. */
    private fun clearing() = change("x", clears = true).replace("core", "else").let(::signed)

    private fun signed(change: String): String {
        val body = change.dropLast(Long.SIZE_BYTES).toByteArray(Charsets.ISO_8859_1)
        val sum =
            ByteArrayOutputStream().also {
                DataOutputStream(
                    it,
                ).writeLong(Adler32().apply { update(body) }.value)
            }
        return body.toString(Charsets.ISO_8859_1) + sum.toString(Charsets.ISO_8859_1)
    }

    @Test
    fun valuesOfEachTypeAreReadPast() {
        val change =
            change("b") { out ->
                listOf<(DataOutputStream) -> Unit>(
                    { it.writeByte(0).also { _ -> it.writeInt(7) } },
                    { it.writeByte(1).also { _ -> it.writeLong(7) } },
                    { it.writeByte(2).also { _ -> it.writeFloat(7f) } },
                    { it.writeByte(3).also { _ -> it.writeBoolean(true) } },
                    { it.writeByte(5).also { _ -> it.writeInt(1) }.also { _ -> it.writeInt(0) } },
                ).forEach { value ->
                    out.writeBoolean(true)
                    out.writeInt(0)
                    value(out)
                    out.writeByte(0)
                }
            }
        assertEquals("b", HarmonyPrefs.value(data("a"), change, "core"))
    }

    @Test
    fun aDamagedLogCountsUpToTheDamage() {
        assertEquals("b", HarmonyPrefs.value(data("a"), change("b") + change("c").dropLast(3), "core"))
        assertEquals("b", HarmonyPrefs.value(data("a"), change("b") + change("c").dropLast(1) + "!", "core"))
        assertEquals("a", HarmonyPrefs.value(data("a"), change("b", version = 1), "core"))
    }

    @Test
    fun aDamagedSettingsFileIsAnError() {
        assertFailsWith<IOException> { HarmonyPrefs.value("{", null, "core") }
        assertNull(HarmonyPrefs.value("{}", null, "core"))
    }
}
