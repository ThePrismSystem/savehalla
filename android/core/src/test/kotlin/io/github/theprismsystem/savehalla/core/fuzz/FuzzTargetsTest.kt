package io.github.theprismsystem.savehalla.core.fuzz

import io.github.theprismsystem.savehalla.core.definitions.netherSx2Cache
import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelperJson
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperRequest
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import java.io.ByteArrayOutputStream
import java.io.File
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
    fun settingsFilesOfAnyTextAreReadOrReported() {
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
        val cache = netherSx2Cache("SLUS-21577" to 0x43598BF3)
        (known.map(String::encodeToByteArray) + cache + noise).forEach(SettingsFuzzer::fuzzerTestOneInput)
    }

    @Test
    fun filesThatPlaceASaveAreReadOrReported() {
        val known =
            listOf(
                "savefile_directory = \"~/saves\"\nsort_savefiles_enable = \"false\"\n",
                """{"default_core_path":"","items":[""" +
                    """{"path":"/g/a.zip#a.gba","core_path":"/c/mgba_libretro_android.so"}]}""",
                """{"items":[1,{"path":2},{"path":"/g/a.gba","core_path":null}]}""",
                """{"items":{}}""",
                "[Core]\nSlotA = 1\nMemcardAPath = /sd/Card.USA.raw\nGCIFolderAPath = /sd/USA\n",
                "[Main.General]\nNANDRootPath = /sd/Wii\n",
                melon("saf://t%"),
                melon("content://com.android.externalstorage.documents/tree/primary%3AS"),
            )
        (known.map(String::encodeToByteArray) + noise).forEach(LibraryFuzzer::fuzzerTestOneInput)
    }

    @Test
    fun savesFromRommThatAreNoUnitOfTheGameAreRefused() {
        val unit = File.createTempFile("known", ".zip")
        try {
            fun zipped(name: String): ByteArray {
                FolderUnit.write(listOf(FolderUnit.Entry(name, byteArrayOf(1), 0)), unit)
                return unit.readBytes()
            }
            val good = zipped("UDATA/${FolderUnitFuzzer.SAVE_ID}/save.bin")
            val known = listOf(good, good.copyOf(good.size / 2), zipped("UDATA/${FolderUnitFuzzer.SAVE_ID}/../x"))
            (known + noise).forEach(FolderUnitFuzzer::fuzzerTestOneInput)
        } finally {
            unit.delete()
        }
    }

    @Test
    fun game7zsOfAnyBytesAreReadOrRefused() {
        val file = File.createTempFile("known", ".7z")
        try {
            SevenZOutputFile(file).use { archive ->
                archive.putArchiveEntry(archive.createArchiveEntry(file, "a.gba"))
                archive.write(ByteArray(MAX_NOISE) { it.toByte() })
                archive.closeArchiveEntry()
            }
            val good = file.readBytes()
            val changed =
                good.indices.flatMap { at ->
                    listOf(0x00, 0x7f, 0xff).map { value -> good.copyOf().also { it[at] = value.toByte() } }
                }
            (listOf(good, good.copyOf(good.size / 2)) + changed + noise).forEach(GameArchiveFuzzer::fuzzerTestOneInput)
        } finally {
            file.delete()
        }
    }

    /** WatermelonDS's preferences with its save folder set to [folder]. */
    private fun melon(folder: String) =
        """<map><boolean name="use_rom_dir" value="false" />""" +
            """<set name="sram_dir"><string>$folder</string></set></map>"""

    private companion object {
        const val SEED = 20261224
        const val RUNS = 500
        const val MAX_NOISE = 256
        const val TRUNCATED = 7
    }
}
