package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

class RecordKeysTest {
    @Test
    fun gameKeysAreStoredAsPackageAndPath() {
        val key = GameKey("org.a", "/g/Odd: Name #2.iso")
        val stored = Json.encodeToString(MapSerializer(GameKey.AsText, Int.serializer()), mapOf(key to 1))
        assertEquals("""{"org.a:/g/Odd: Name #2.iso":1}""", stored)
        assertEquals(mapOf(key to 1), Json.decodeFromString(MapSerializer(GameKey.AsText, Int.serializer()), stored))
        assertEquals(GameKey("", "/g/a: b.iso"), GameKey.parse("/g/a: b.iso"))
    }

    @Test
    fun aStatesConflictIsNotTheSaveOfAGameWithASimilarName() {
        val state = ConflictKey(GameKey("org.a", "/g/X"), "states/X.2")
        assertNotEquals(state.toString(), ConflictKey(GameKey("org.a", "/g/X#2")).toString())
        assertEquals(state, ConflictKey.parse(state.toString()))
        assertEquals(ConflictKey(GameKey("org.a", "/g/X#2")), ConflictKey.parse("org.a:/g/X#2"))
    }

    @Test
    fun sigilsStateIsPerPackageAndForHakuxPerGame() {
        val halo = GameIdentity("xbox", "4D530004", "4D530004", "MS-004", 0)
        val hakux = SigilStateKey.of("com.hakux", halo, "hakux")
        assertEquals("com.hakux:xbox/hakux/4D530004", hakux.toString())
        val switch = SigilStateKey.of("dev.eden", halo.copy(platform = "switch"), "eden")
        assertEquals("dev.eden:switch/eden", switch.toString())
        listOf(hakux, switch).forEach { assertEquals(it, SigilStateKey.parse(it.toString())) }
        assertEquals(SigilStateKey("", "switch", "eden"), SigilStateKey.parse("switch/eden"))
        assertEquals("switch/eden", SigilStateKey("", "switch", "eden").toString())
        assertEquals(SigilStateKey("", "switch", ""), SigilStateKey.parse("switch"))
    }

    @Test
    fun refusalsSayWhatToDoNext() {
        assertEquals(Refusal.PickProfile(listOf("a", "b")), Refusal.of("AMBIGUOUS", null, listOf("a", "b")))
        // Two Dolphin cards of different sizes, or two emulator folders: no profile to choose.
        val files = Refusal.of("AMBIGUOUS", "MemoryCardA.USA.raw\nMemoryCardA.USA.59.raw")
        assertEquals(
            "SaveHalla can't tell which of these the emulator uses: MemoryCardA.USA.raw, MemoryCardA.USA.59.raw",
            files.message,
        )
        assertIs<Refusal.AmbiguousFiles>(Refusal.of("AMBIGUOUS"))
        assertEquals("UNCOLLECTED: card", Refusal.of("UNCOLLECTED", "card").message)
        val io = assertIs<Refusal.Io>(Refusal.of("IO", "x.gci", state = byteArrayOf(1)))
        assertEquals("IO: x.gci", io.message)
        assertEquals(listOf<Byte>(1), io.state?.toList())
        assertEquals("DAMAGED", Refusal.of("DAMAGED").message)
        assertEquals(
            "Another app uploaded this Xbox save in a form that SaveHalla can't use. Restore an older save, or play " +
                "on with the save on this device.",
            Refusal.of("NEEDS_KEY", "xbox_signature_key").message,
        )
        assertEquals("Pick which profile's saves to sync", Refusal.PickProfile(listOf("a", "b")).message)
        assertFailsWith<IllegalArgumentException> { Refusal.PickProfile(listOf("only")) }
    }
}
