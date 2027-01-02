package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** A card file here is its IDs, one in each line. */
class OwnSavesRestorerTest {
    private val dir: File = Files.createTempDirectory("units").toFile()
    private val restored = mutableListOf<String>()
    private val sigil =
        object : SaveRestorer {
            override fun restore(
                request: RestoreRequest,
                unit: File,
            ) = RestoreResult.Restored(byteArrayOf(1)).also { restored += unit.name }
        }
    private val restorer =
        OwnSavesRestorer(sigil) { card ->
            when (val text = card.readText()) {
                "damaged" -> throw UnreadableCard("DAMAGED")
                "gone" -> throw IOException("gone")
                else -> text.lines()
            }
        }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun unit(bytes: ByteArray) = File(dir, "a.unit").apply { writeBytes(bytes) }

    private fun card(vararg ids: String) = ids.joinToString("\n").encodeToByteArray()

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray {
        val file = File(dir, "made.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            files.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
            }
        }
        return file.readBytes().also { file.delete() }
    }

    private fun gci(code: String) = code.encodeToByteArray() + ByteArray(100)

    private fun restore(
        platform: String,
        id: String,
        unit: ByteArray,
        discs: List<String> = emptyList(),
    ): RestoreResult = restore(GameIdentity(platform, id, id, id, 0), unit, discs)

    private fun restore(
        game: GameIdentity,
        unit: ByteArray,
        discs: List<String> = emptyList(),
        options: Map<String, String> = emptyMap(),
    ): RestoreResult {
        val collect = CollectRequest(game, "a", "", dir.path, emptyList(), options, null, null, discIds = discs)
        return restorer.restore(RestoreRequest(collect, false), unit(unit)).also {
            assertEquals(listOf("a.unit"), dir.list()?.toList(), "a file was left")
        }
    }

    private fun assertRestores(result: RestoreResult) {
        assertIs<RestoreResult.Restored>(result)
        assertEquals(listOf("a.unit"), restored)
        restored.clear()
    }

    private fun assertRefuses(result: RestoreResult) {
        assertEquals(RestoreResult.Refused(Refusal.OtherGames), result)
        assertEquals(emptyList(), restored)
    }

    @Test
    fun aCardWithTheGamesSaveIsRestoredWithTheOthersOnIt() {
        assertRestores(restore("psx", "SCUS-94900", card("SCUS-94900")))
        assertRestores(restore("psx", "SCUS-94900", card("SCUS-94163", "SCUS-94900")))
        assertRestores(restore("ps2", "SLUS-20152", card("SLUS-20312", "", "SLUS-20152")))
    }

    @Test
    fun aCardWithOnlyOtherGamesIsRefusedBeforeAnythingIsWritten() {
        assertRefuses(restore("psx", "SCUS-94900", card("SCUS-94163")))
        assertRefuses(restore("ps2", "SLUS-20152", card("SLUS-20312", "SLES-50330")))
    }

    @Test
    fun anyDiscOfTheGameCounts() {
        val discs = listOf("SCUS-94163", "SCUS-94164", "SCUS-94165")
        assertRestores(restore("psx", "SCUS-94165", card("SCUS-94163"), discs))
        assertRefuses(restore("psx", "SCUS-94165", card("SCUS-94163")))
    }

    @Test
    fun anotherRegionsSaveIsTheGamesOnlyWithItsId() {
        assertRestores(restore("psx", "SLPS-01222", card("SLPS-01222")))
        assertRestores(restore("psx", "SLPS-01222", card("SLPM-86023"), listOf("SLPS-01222", "SLPM-86023")))
        assertRefuses(restore("psx", "SLPS-01222", card("SLUS-00748")))
        // Sigil compares letter by letter.
        assertRefuses(restore("psx", "slps-01222", card("SLPS-01222")))
    }

    @Test
    fun aUnitWithoutIdsIsSigilsToJudge() {
        assertRestores(restore("psx", "SCUS-94900", card("")))
        assertRestores(restore("psx", "SCUS-94900", "damaged".encodeToByteArray()))
        assertRestores(restore("dreamcast", "T13301N", card("T1219N")))
        assertRestores(restore("psp", "ULUS10041", card("ULUS10064")))
    }

    @Test
    fun aCardThatCantBeReadIsNotGivenToSigil() {
        val refused = assertIs<RestoreResult.Refused>(restore("psx", "SCUS-94900", "gone".encodeToByteArray()))
        assertEquals(
            "SaveHalla can't open the save to restore (gone). Restore an older save, or play on with the " +
                "save on this device.",
            refused.why.message,
        )
        assertIs<RestoreResult.Refused>(restore("psx", "SCUS-94900", byteArrayOf(0x50, 0x4B, 3, 4, 9)))
        assertEquals(emptyList(), restored)
    }

    @Test
    fun aGameCubeSaveNamesItsGameAtItsStart() {
        listOf("ngc", "gamecube").forEach { system ->
            assertRestores(restore(system, "47534845", gci("GSHE")))
            assertRefuses(restore(system, "47534845", gci("GMSE")))
            assertRestores(restore(system, "47534845", zip("a.gci" to gci("GMSE"), "b.gci" to gci("GSHE"))))
            assertRefuses(restore(system, "47534845", zip("a.gci" to gci("GMSE"), "b.gci" to gci("GALE"))))
        }
    }

    /** Sunshine and its mod Eclipse. The mod's save goes back after the restore, which would leave the game none. */
    @Test
    fun aGciFolderTakesNoUnitWithOnlyTheSavesOfAnotherMaker() {
        val restoreMario = { unit: ByteArray, maker: String?, options: Map<String, String> ->
            val game = GameIdentity("gamecube", "474D5345", "GMSE", "GMSE", 0, maker = maker)
            restore(game, unit, options = options)
        }
        val folder = mapOf("SlotA" to "8")
        assertRestores(restoreMario(gci("GMSE01"), "01", folder))
        assertRefuses(restoreMario(gci("GMSE04"), "01", folder))
        assertRefuses(restoreMario(gci("GMSE04"), "01", emptyMap()))
        assertRestores(restoreMario(zip("a.gci" to gci("GMSE04"), "b.gci" to gci("GMSE01")), "01", folder))
        assertRefuses(restoreMario(zip("a.gci" to gci("GMSE04")), "01", folder))
        // Nothing tells the two apart on a card file, or without the maker of the disc.
        assertRestores(restoreMario(gci("GMSE04"), "01", mapOf("SlotA" to "1")))
        assertRestores(restoreMario(gci("GMSE04"), null, folder))
    }

    @Test
    fun aZipCanHaveTwoCards() {
        val mine = "Game.mcr" to card("SCUS-94900")
        val other = "Game.1.mcr" to card("SCUS-94163")
        assertRestores(restore("psx", "SCUS-94900", zip(other, mine)))
        assertRefuses(restore("psx", "SCUS-94900", zip(other)))
    }

    @Test
    fun aZipCanHaveTheFoldersOfACard() {
        val files =
            listOf(
                "BASLUS-20152DATA/a.bin",
                "Mine.ps2/BASLUS-20152DATA/a.bin",
                "BADATA-SYSTEM/a.sys",
                "BISLPS-25001DATA/a.bin",
            ).map { it to ByteArray(4) }
        val folders = "Mine.ps2/" to ByteArray(0)
        assertRestores(restore("ps2", "SLUS-20152", zip(files[0], files[2])))
        assertRestores(restore("ps2", "SLUS-20152", zip(folders, files[1], files[3])))
        assertRefuses(restore("ps2", "SLUS-20152", zip(files[2], files[3])))
    }

    private fun marked(
        unit: ByteArray,
        json: String,
        size: Int = json.length,
    ): ByteArray {
        val length =
            ByteBuffer
                .allocate(Int.SIZE_BYTES)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(size)
                .array()
        return unit + json.encodeToByteArray() + length + "ARGOSY".encodeToByteArray() + byteArrayOf(1, 0)
    }

    @Test
    fun theNoteOfAHardcoreSaveIsNoPartOfTheUnit() {
        val hardcore = """{"v":1,"h":true}"""
        assertRestores(restore("psx", "SCUS-94900", marked(card("SCUS-94900"), hardcore)))
        assertRefuses(restore("psx", "SCUS-94900", marked(card("SCUS-94163"), hardcore)))
        // No note of a hardcore save, so they are bytes of the unit, as they are for sigil.
        assertRefuses(restore("psx", "SCUS-94900", marked(card("SCUS-94900"), """{"v":1,"h":false}""")))
        assertRefuses(restore("psx", "SCUS-94900", marked(card("SCUS-94900"), hardcore, size = 5000)))
        assertRefuses(restore("psx", "SCUS-94900", marked(card("SCUS-94900"), hardcore, size = -1)))
    }
}
