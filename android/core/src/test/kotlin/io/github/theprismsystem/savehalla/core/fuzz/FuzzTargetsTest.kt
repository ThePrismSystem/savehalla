package io.github.theprismsystem.savehalla.core.fuzz

import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelperJson
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperRequest
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import kotlin.test.Test

/** Runs the fuzz targets over known inputs and seeded noise, so each one builds and runs between fuzzing runs. */
class FuzzTargetsTest {
    private val random = Random(SEED)
    private val noise = List(RUNS) { random.nextBytes(random.nextInt(MAX_NOISE)) }

    private fun frame(header: String) =
        ByteArrayOutputStream().also { FrameCodec.write(it, header.encodeToByteArray()) }.toByteArray()

    @Test
    fun helperFramesOfAnyBytesFailOnlyTheWaysTheHelperHandles() {
        val hello =
            frame(
                HelperJson.json.encodeToString(
                    HelperRequest.serializer(),
                    Hello(1, HelperProtocol.VERSION, 1, listOf("org.example.emulator")),
                ),
            )
        val known =
            listOf(hello, hello + hello, hello.copyOf(TRUNCATED), frame("""{"op":"Nope","id":3}"""), frame("[1,2"))
        (known + noise).forEach(HelperFrameFuzzer::fuzzerTestOneInput)
    }

    @Test
    fun settingsFilesOfAnyTextAreReadWithoutThrowing() {
        val known =
            listOf(
                """<map><string name="customUserDirPath">/sdcard/Dolphin</string></map>""",
                """<map><set name="game_path">  <string>/sdcard/Games</string></set></map>""",
                "[UI]\nPaths\\save_directory=/sdcard/saves\n",
                "content_root = \"/sdcard/Xenia\" # where games are\n",
                "pref-path: '/sdcard/Vita/'\n",
                """<!DOCTYPE map [<!ENTITY a "b">]><map>&a;</map>""",
                """<GamePaths><Entry>/sdcard/Wii U</Entry></GamePaths>""",
                // Found by ClusterFuzzLite: a folder link with a broken escape.
                "saf://t%\n",
            )
        (known.map(String::encodeToByteArray) + noise).forEach(SettingsFuzzer::fuzzerTestOneInput)
    }

    private companion object {
        const val SEED = 20261224
        const val RUNS = 500
        const val MAX_NOISE = 256
        const val TRUNCATED = 7
    }
}
