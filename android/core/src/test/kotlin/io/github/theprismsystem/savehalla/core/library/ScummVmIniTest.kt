package io.github.theprismsystem.savehalla.core.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScummVmIniTest {
    @Test
    fun aGameIsASectionWithAFolder() {
        val ini =
            """
            [scummvm]
            path=/sdcard/none
            savepath=/storage/emulated/0/Saves

            [monkey-cd]
            description=The Secret of Monkey Island (CD/DOS)
            path=/storage/1234-ABCD/Games/monkey/

            [sky]
            path=/saf/primary%3AGames%2FScumm/sky
            [sky-de]
            path=/storage/emulated/0/Games/Scumm/sky
            [queen]
            path=/storage/emulated/0/queen
            savepath=/storage/emulated/0/queen/saves
            [tentacle]
            path=relative/tentacle
            [keymapper]
            a=b
            """.trimIndent()
        assertEquals(
            listOf(
                "monkey-cd" to "/storage/1234-ABCD/Games/monkey",
                "sky" to "$SHARED/Games/Scumm/sky",
                "sky-de" to "$SHARED/Games/Scumm/sky",
            ),
            ScummVmIni.games(ini),
        )
    }

    @Test
    fun namesInPunycodeAreReadBack() {
        // Made with Python's punycode codec from the UTF-8 bytes, each as one character, as ScummVM does.
        assertEquals("$SHARED/Größe", ScummVmIni.path("$SHARED/xn--Gre-vda8i5cb"))
        assertEquals("$SHARED/Zork: Nemesis?", ScummVmIni.path("$SHARED/xn--Zork Nemesis-rai06fxc"))
        assertEquals("$SHARED/ends. ", ScummVmIni.path("$SHARED/xn--ends. -"))
        assertEquals("$SHARED/Łā x", ScummVmIni.path("$SHARED/xn--yy x-fab28bfa"))
        assertEquals("$SHARED/Games/sky", ScummVmIni.path("/saf/xn--primary3AGames-wa09c/sky"))
    }

    @Test
    fun aNameThatIsNoPunycodeStaysAsItIs() {
        listOf("xn--Aé", "xn--a-!", "xn--a-zzzzzzzzzzzz", "xn--a-z").forEach {
            assertEquals("$SHARED/$it", ScummVmIni.path("$SHARED/$it"))
        }
        // Bytes that aren't UTF-8.
        assertEquals("$SHARED/xn--a-ihac", ScummVmIni.path("$SHARED/xn--a-ihac"))
    }

    @Test
    fun aFolderOfAnotherAppHasNoPath() {
        assertNull(ScummVmIni.path("/saf/broken%zz/a"))
        assertNull(ScummVmIni.path("/saf/novolume/a"))
        assertNull(ScummVmIni.path("relative"))
    }

    @Test
    fun punycodeIsDecodedAsTheStandardSays() {
        fun decoded(text: String) = Punycode.decode(text)?.joinToString("") { String(Character.toChars(it)) }
        // RFC 3492, 7.1: (B) Chinese, (I) Russian and (L) Japanese.
        assertEquals("他们为什么不说中文", decoded("ihqwcrb4cv8a8dqg056pqjye"))
        assertEquals("почемужеонинеговорятпорусски", decoded("b1abfaaepdrnnbgefbadotcwatmq2g4l"))
        assertEquals("3年B組金八先生", decoded("3B-ww4c5e180e575a65lsy2b"))
        assertEquals("Games ", decoded("Games -"))
    }

    private companion object {
        const val SHARED = "/storage/emulated/0"
    }
}
