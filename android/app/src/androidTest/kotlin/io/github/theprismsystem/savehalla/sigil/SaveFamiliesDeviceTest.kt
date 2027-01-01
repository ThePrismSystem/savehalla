package io.github.theprismsystem.savehalla.sigil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nendo.sigil.PosixFileAccess
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.N64Rom
import io.github.theprismsystem.savehalla.core.share.SaveFamilies
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.assertEquals

/**
 * Copies a save through each pair of [SaveFamilies] with the real sigil: from one emulator to the other, and
 * from there to an empty folder of the first. The copy is to be what the emulator itself would have written,
 * and the save of another game on the same card stays.
 */
@RunWith(AndroidJUnit4::class)
class SaveFamiliesDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val work = File(instrumentation.targetContext.filesDir, "families")
    private val collector = SigilSaveCollector { PosixFileAccess }
    private val restorer = SigilSaveRestorer { PosixFileAccess }

    @Before
    @After
    fun clean() {
        work.deleteRecursively()
    }

    /** One emulator of a console. [put] writes a game's save as the emulator does. */
    private inner class Side(
        val layout: String,
        val options: Map<String, String> = emptyMap(),
        val n64: (GameIdentity) -> N64Rom? = { null },
        val install: (File) -> Unit = {},
        val put: ((root: File, saves: Map<GameIdentity, Byte>) -> Unit)? = null,
    ) {
        private fun listing(root: File): List<String> {
            val top =
                root
                    .listFiles()
                    .orEmpty()
                    .filter { it.isFile }
                    .map { it.name }
            val below =
                collector.subdirs(layout).flatMap { folder ->
                    File(root, folder)
                        .walkTopDown()
                        .filter { it.exists() }
                        .map { it.relativeTo(root).path + if (it.isDirectory) "/" else "" }
                }
            return top + below
        }

        fun request(
            root: File,
            of: GameIdentity,
        ): CollectRequest {
            val rom = n64(of)
            val listing = rom?.let { listing(root).map(it::forSigil) } ?: listing(root)
            val content = "/roms/${of.titleId}.bin"
            return CollectRequest(of, layout, content, root.path, listing, options, null, null, n64 = rom)
        }

        fun collect(
            root: File,
            of: GameIdentity,
            into: File,
        ): CollectResult = collector.collect(request(root, of), into)
    }

    private fun root(name: String) = File(work, name).apply { mkdirs() }

    /** What goes wrong with a copy from [a] to [b] and back, or null when it is right. */
    private fun problem(
        a: Side,
        b: Side,
        game: GameIdentity,
        other: GameIdentity,
    ): String? {
        work.deleteRecursively()
        val put = a.put ?: return null
        val (from, to, back) = listOf("from", "to", "back").map(::root)
        listOf(a to from, b to to, a to back).forEach { (side, root) -> side.install(root) }
        put(from, mapOf(game to 1))
        b.put?.invoke(to, mapOf(other to 2))
        val others = b.collect(to, other, File(work, "others")) as? CollectResult.Collected
        val unit = File(work, "unit")
        val first =
            a.collect(from, game, unit) as? CollectResult.Collected ?: return "nothing to collect from the first"
        val there = restorer.restore(RestoreRequest(b.request(to, game), true, first.artifact), unit)
        if (there !is RestoreResult.Restored) return "to the second: $there"
        val second =
            b.collect(to, game, File(work, "second")) as? CollectResult.Collected ?: return "nothing in the second"
        val left = b.collect(to, other, File(work, "left")) as? CollectResult.Collected
        val returned =
            restorer.restore(
                RestoreRequest(a.request(back, game), true, second.artifact),
                File(work, "second"),
            )
        if (returned !is RestoreResult.Restored) return "back: $returned"
        val again = a.collect(back, game, File(work, "again")) as? CollectResult.Collected ?: return "nothing came back"
        return when {
            again.contentHash != first.contentHash -> "another save came back"
            left?.contentHash != others?.contentHash -> "the other game's save changed"
            second.contentHash != first.contentHash -> "the second has another hash"
            else -> native(b, game)?.takeIf { it != second.contentHash }?.let { "not what the second writes itself" }
        }
    }

    /** The hash of the save when [side]'s emulator wrote it itself. */
    private fun native(
        side: Side,
        game: GameIdentity,
    ): String? {
        val put = side.put ?: return null
        val root = root("native")
        side.install(root)
        put(root, mapOf(game to 1))
        return (side.collect(root, game, File(work, "own")) as? CollectResult.Collected)?.contentHash
    }

    private fun check(
        platform: String,
        games: Pair<String, String>,
        saves: (String) -> String = { it },
        sides: List<Side>,
    ) {
        val (game, other) = games.toList().map { GameIdentity(platform, it, saves(it), it, 0) }
        val layouts = sides.map { it.layout }.toSet()
        layouts.forEach { assertEquals(layouts, SaveFamilies.layoutsWith(it, platform), it) }
        val problems =
            sides.flatMap { a ->
                sides.filter { it != a }.mapNotNull { b ->
                    problem(a, b, game, other)?.let { "${a.layout}${a.options} -> ${b.layout}${b.options}: $it" }
                }
            }
        assertEquals("", problems.joinToString("\n"))
    }

    private fun File.put(
        path: String,
        bytes: ByteArray,
    ) = File(this, path).apply { parentFile?.mkdirs() }.writeBytes(bytes)

    private fun File.fill(
        path: String,
        byte: Byte,
        size: Int = 64,
    ) = put(path, ByteArray(size) { byte })

    private fun ps1(saves: Map<GameIdentity, Byte>) = SyntheticSaves.ps1Card(saves.mapKeys { "BA${it.key.titleId}" })

    private fun oneCard(path: String): (File, Map<GameIdentity, Byte>) -> Unit =
        { root, saves -> root.put(path, ps1(saves)) }

    private fun ownFile(
        extension: String,
        bytes: (GameIdentity, Byte) -> ByteArray,
    ): (File, Map<GameIdentity, Byte>) -> Unit =
        { root, saves -> saves.forEach { (of, fill) -> root.put("${of.titleId}$extension", bytes(of, fill)) } }

    @Test
    fun playStation() {
        val own = ownFile(".srm") { of, fill -> ps1(mapOf(of to fill)) }
        check(
            "psx",
            "SCUS-94163" to "SCUS-94900",
            sides =
                listOf(
                    Side("duckstation", mapOf("Card1Type" to "Shared"), put = oneCard("memcards/shared_card_1.mcd")),
                    Side("duckstation", mapOf("Card1Type" to "PerGame")) { root, saves ->
                        saves.forEach { (of, fill) -> root.put("memcards/${of.titleId}_1.mcd", ps1(mapOf(of to fill))) }
                    },
                    Side("armsx1", put = oneCard("psxlab/cards/card1.mcd")),
                    Side("swanstation", put = own),
                    Side("mednafen_psx_hw", put = own),
                    Side("mednafen_psx", put = own),
                    Side("pcsx_rearmed", put = own),
                ),
        )
    }

    private fun sfoFolders(folder: String): (File, Map<GameIdentity, Byte>) -> Unit =
        { root, saves ->
            saves.forEach { (of, fill) ->
                val name = "${of.saveId}DATA00"
                val sfo =
                    mapOf(
                        "CATEGORY" to "MS",
                        "SAVEDATA_DIRECTORY" to name,
                        "SAVEDATA_FILE_LIST" to "DATA.BIN",
                        "SAVEDATA_PARAMS" to "params",
                    )
                SyntheticSfo.write(File(root, "$folder/$name/PARAM.SFO"), sfo)
                root.fill("$folder/$name/DATA.BIN", fill)
            }
        }

    @Test
    fun psp() =
        check(
            "psp",
            "ULUS10041" to "ULUS10064",
            sides =
                listOf("ppsspp_standalone", "ppsspp").map {
                    Side(it, put = sfoFolders(collector.subdirs(it).single()))
                },
        )

    @Test
    fun ps3() =
        check(
            "ps3",
            "BLUS31426" to "BLUS30443",
            sides =
                listOf("aps3e", "armsx3", "rpcs3").map { layout ->
                    Side(
                        layout,
                        install = { it.put("$PS3_USER/localusername", "User".toByteArray()) },
                        put = sfoFolders("$PS3_USER/savedata"),
                    )
                },
        )

    /** A raw save, and what DeSmuME adds to it. */
    private fun dsv(fill: Byte): ByteArray {
        val text = "|<--Snip above here to create a raw sav by excluding this DeSmuME savedata footer:"
        val numbers = ByteBuffer.allocate(6 * Int.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        listOf(DS_SAVE, DS_SAVE, 2, 2, DS_SAVE, 0).forEach(numbers::putInt)
        return raw(fill) + text.toByteArray() + numbers.array() + "|-DESMUME SAVE-|".toByteArray()
    }

    private fun raw(fill: Byte) = ByteArray(DS_SAVE) { fill }

    @Test
    fun ds() {
        val srm = ownFile(".srm") { _, fill -> raw(fill) }
        check(
            "nds",
            "AMCE" to "ASME",
            sides =
                listOf(
                    Side("melonds", put = ownFile(".sav") { _, fill -> raw(fill) }),
                    Side("libretro", put = srm),
                    Side("melondsds", put = srm),
                    Side("desmume", put = ownFile(".dsv") { _, fill -> dsv(fill) }),
                ),
        )
    }

    /** RetroArch's cores have the clock of a cart apart. Standalone mGBA, and so PokeDaisy, has it at the end. */
    @Test
    fun gameBoyAndAdvance() {
        fun sides(
            size: Int,
            vararg cores: String,
        ) = cores.map { Side(it, put = ownFile(".srm") { _, fill -> ByteArray(size) { fill } }) } +
            Side("mgba_standalone", put = ownFile(".sav") { _, fill -> ByteArray(size) { fill } })
        listOf("gb", "gbc").forEach { console ->
            check(
                console,
                "POKEMON_GLDAAUE" to "ZELDA",
                sides = sides(GB_SAVE, "gambatte", "mgba", "sameboy", "vbam"),
            )
        }
        check("gba", "BPEE" to "AMTE", sides = sides(GBA_SAVE, "mgba", "gpsp", "vba_next", "vbam"))
    }

    /** RetroArch's core keeps every kind of save in one file, with SRAM after the EEPROM and four controller paks. */
    @Test
    fun nintendo64() {
        val srm =
            ownFile(".srm") { _, fill ->
                val all = ByteArray(0x48800) { if (it in 0x800 until 0x20800) 0 else -1 }
                N64Rom.turnedForSigil("a.sra", n64Sram(fill)).copyInto(all, 0x20800)
            }
        check(
            "n64",
            "NSME" to "NZLE",
            sides =
                listOf(
                    Side("mupen64plus_next", put = srm),
                    Side("mupen64plus_standalone", n64 = ::n64) { root, saves ->
                        saves.forEach { (of, fill) -> root.put("${n64(of).saveName}.sra", n64Sram(fill)) }
                    },
                ),
        )
    }

    @Test
    fun switch() {
        val user = "125D2DBAEBDEB11000296E1E1ECBF401"
        val users = "nand/system/save/8000000000000010/su/avators/profiles.dat"
        check(
            "switch",
            "0100F2C0115B6000" to "0100000000010000",
            sides =
                listOf("eden", "citron", "lemon").map { layout ->
                    Side(layout, install = { it.put(users, SyntheticSaves.edenUsers(user)) }) { root, saves ->
                        saves.forEach { (of, fill) ->
                            root.fill("nand/user/save/0000000000000000/$user/${of.saveId}/save.bin", fill)
                        }
                    }
                } +
                    Side("peanuts") { root, saves ->
                        saves.forEach { (of, fill) -> root.fill("saves/${of.saveId}/save.bin", fill) }
                    },
        )
    }

    private companion object {
        const val PS3_USER = "dev_hdd0/home/00000001"
        const val GB_SAVE = 0x8000
        const val GBA_SAVE = 0x20000
        const val DS_SAVE = 8192
    }
}
