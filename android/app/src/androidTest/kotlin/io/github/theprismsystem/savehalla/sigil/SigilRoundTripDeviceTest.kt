package io.github.theprismsystem.savehalla.sigil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nendo.sigil.PosixFileAccess
import io.github.theprismsystem.savehalla.core.backup.CardTitles
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.OwnSavesRestorer
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.library.N64Rom
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Each layout through the real sigil, asked the way a sync asks it. It gets the files a sync would
 * list and the options the definition reads. A save is collected, played on, and restored.
 */
@RunWith(AndroidJUnit4::class)
class SigilRoundTripDeviceTest {
    private val work = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "round-trip")
    private val collector = SigilSaveCollector { PosixFileAccess }
    private val restorer = SigilSaveRestorer { PosixFileAccess }

    @Before
    @After
    fun clean() {
        work.deleteRecursively()
    }

    /** An emulator's game. [other] is a second one, whose save is on the same card when they share one. */
    private inner class Case(
        val layout: String,
        val game: GameIdentity,
        val other: GameIdentity,
        val options: Map<String, String> = emptyMap(),
        val content: String = "Game (USA)",
        val name: String = layout,
        val n64: (GameIdentity) -> N64Rom? = { null },
        /** What the emulator makes on its first start, before any save. */
        val install: (root: File) -> Unit = {},
        val put: Case.(root: File, saves: Map<GameIdentity, Byte>) -> Unit,
    ) {
        /** What a sync walks: the files in the root, and all of the layout's own folders. */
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
                        .filter { it.isFile || it.list().orEmpty().isEmpty() }
                        .filter { it.exists() }
                        .map { it.relativeTo(root).path + if (it.isDirectory) "/" else "" }
                }
            return top + below
        }

        fun request(
            root: File,
            of: GameIdentity = game,
            state: ByteArray? = null,
        ): CollectRequest {
            val file = if (of == game) content else "Other (USA)"
            val rom = n64(of)
            val listing = rom?.let { listing(root).map(it::forSigil) } ?: listing(root)
            return CollectRequest(of, layout, "/roms/$file.chd", root.path, listing, options, null, state, n64 = rom)
        }

        fun collect(
            root: File,
            into: String,
            of: GameIdentity = game,
            state: ByteArray? = null,
        ): CollectResult.Collected {
            val result = collector.collect(request(root, of, state), File(work, into))
            return assertIs<CollectResult.Collected>(result, "$name: $result")
        }

        fun roundTrip(): Set<String> {
            val root = File(work, "$name/root").apply { mkdirs() }
            install(root)
            put(root, mapOf(game to 1, other to 2))
            val first = collect(root, "first")
            val others = collect(root, "others", other).contentHash

            put(root, mapOf(game to 3, other to 2))
            val played = collect(root, "played", state = first.state)
            assertEquals(SaveChange.CHANGED, played.change, name)
            assertNotEquals(first.contentHash, played.contentHash, name)

            val back = RestoreRequest(request(root, state = played.state), overwriteLocal = false)
            val restored = restorer.restore(back, File(work, "first"))
            assertIs<RestoreResult.Restored>(restored, "$name: $restored")
            val after = collect(root, "after", state = restored.state)
            assertEquals(SaveChange.UNCHANGED, after.change, name)
            assertEquals(first.contentHash, after.contentHash, name)
            assertEquals(others, collect(root, "others", other).contentHash, "$name: the other game's save")

            // Another device, which has no save yet.
            val empty = File(work, "$name/empty").apply { mkdirs() }
            install(empty)
            val installed = filesIn(empty)
            val pulled = restorer.restore(RestoreRequest(request(empty), overwriteLocal = false), File(work, "first"))
            assertIs<RestoreResult.Restored>(pulled, "$name: $pulled")
            assertEquals(first.contentHash, collect(empty, "pulled").contentHash, "$name on an empty device")
            return filesIn(empty) - installed
        }
    }

    /** The files under [root], and the folders with nothing in them. */
    private fun filesIn(root: File): Set<String> =
        root
            .walkTopDown()
            .filter { it != root && (it.isFile || it.list().orEmpty().isEmpty()) }
            .map { it.relativeTo(root).path }
            .toSet()

    private fun id(
        platform: String,
        title: String,
        save: String = title,
    ) = GameIdentity(platform, title, save, title, 0)

    private fun File.fill(
        path: String,
        byte: Byte,
    ) = File(this, path).apply { parentFile?.mkdirs() }.writeBytes(ByteArray(64) { byte })

    private val ff7 = id("psx", "SCUS-94163")
    private val crash = id("psx", "SCUS-94900")

    private fun ps1(saves: Map<GameIdentity, Byte>) =
        SyntheticSaves.ps1Card(saves.mapKeys { (game, _) -> SAVE_PREFIX + game.titleId })

    /** One card for both games at [path]. */
    private fun sharedPs1(path: String): Case.(File, Map<GameIdentity, Byte>) -> Unit =
        { root, saves -> File(root, path).apply { parentFile?.mkdirs() }.writeBytes(ps1(saves)) }

    /** A card for each game, at the path [name] gives its content's name. */
    private fun ownPs1(name: (String) -> String): Case.(File, Map<GameIdentity, Byte>) -> Unit =
        { root, saves ->
            saves.forEach { (of, fill) ->
                val path = name(if (of == game) content else "Other (USA)")
                File(root, path).apply { parentFile?.mkdirs() }.writeBytes(ps1(mapOf(of to fill)))
            }
        }

    @Test
    fun duckstation() {
        val definition = DefinitionLoader.loadAll().single { it.id == "duckstation" }
        val type = definition.options.single { it.option == "Card1Type" }.default
        assertEquals("PerGameTitle", type)
        val disc = "/roms/Final Fantasy VII (USA) (Disc 1).chd"
        val target = GameTarget(LocalGame(disc, 0, 0, "psx", ff7, null), 1, disc)
        // Named after the title, as DuckStation will look for it, with no card there to tell.
        val content = requireNotNull(CardTitles.guessFor(target)).removeSuffix(".cue")
        val named =
            Case(
                "duckstation",
                ff7,
                crash,
                mapOf("Card1Type" to type!!),
                content,
                put = ownPs1 { "memcards/${it}_1.mcd" },
            )
        assertEquals(setOf("memcards/Final Fantasy VII (USA)_1.mcd"), named.roundTrip())
        val shared =
            Case(
                "duckstation",
                ff7,
                crash,
                mapOf("Card1Type" to "Shared"),
                name = "duckstation-shared",
                put = sharedPs1("memcards/shared_card_1.mcd"),
            )
        assertEquals(setOf("memcards/shared_card_1.mcd"), shared.roundTrip())
    }

    @Test
    fun armsx1() {
        val case = Case("armsx1", ff7, crash, put = sharedPs1("psxlab/cards/card1.mcd"))
        assertEquals(setOf("psxlab/cards/card1.mcd"), case.roundTrip())
    }

    @Test
    fun retroArchPlayStation() {
        val names =
            listOf("pcsx_rearmed", "swanstation", "mednafen_psx").associateWith { core ->
                Case(core, ff7, crash, put = ownPs1 { "$it.srm" }).roundTrip()
            }
        assertEquals(emptyMap(), names.filterValues { "Game (USA).srm" !in it })
    }

    @Test
    fun pcsx2FolderCard() {
        val names =
            DefinitionLoader
                .loadAll()
                .single { it.id == "armsx2" }
                .options
                .map { it.option }
        assertTrue("Slot1_Filename" in names, names.toString())
        val games = id("ps2", "SLUS-20152") to id("ps2", "SLUS-20312")
        // EmuCoreX can have only the second slot in use.
        val second =
            DefinitionLoader.loadAll().single { it.id == "emucorex" }.withCards(
                mapOf(
                    "Slot2_Filename" to "Mine.ps2",
                ),
            )
        listOf(mapOf("Slot1_Filename" to "Mine.ps2"), second).forEach { options ->
            clean()
            val case =
                Case("pcsx2_standalone", games.first, games.second, options) { root, saves ->
                    val card = File(root, "memcards/Mine.ps2").apply { mkdirs() }
                    // PCSX2's folder card is formatted once this file says so.
                    val formatted = ByteArray(0x2000).also { it[0x151] = 0x2B }
                    "Sony PS2 Memory Card Format 1.2.0.0".toByteArray().copyInto(formatted)
                    File(card, "_pcsx2_superblock").writeBytes(formatted)
                    saves.forEach { (of, fill) -> card.fill("$SAVE_PREFIX${of.titleId}/data.bin", fill) }
                }
            // With no card there, sigil makes the file card PCSX2 would.
            assertEquals(setOf("memcards/Mine.ps2"), case.roundTrip(), "$options")
        }
    }

    @Test
    fun azahar() {
        val case =
            Case(
                "azahar",
                id("3ds", "0004000000033500", "00040000/00033500"),
                id("3ds", "0004000000030800", "00040000/00030800"),
            ) { root, saves ->
                saves.forEach { (of, fill) ->
                    val data = "$CONSOLE/title/${of.saveId}/data"
                    root.fill("$data/00000001/save.bin", fill)
                    root.fill("$data/00000001.metadata", 0)
                }
            }
        assertEquals(2, case.roundTrip().size)
    }

    /** Some games look for a folder they made and break without it, so an empty one is part of the save. */
    @Test
    fun edenKeepsEmptyFolders() {
        val user = "125D2DBAEBDEB11000296E1E1ECBF401"
        val saves = "nand/user/save/0000000000000000/$user"
        val users = "nand/system/save/8000000000000010/su/avators/profiles.dat"
        val case =
            Case(
                "eden",
                id("switch", "0100F2C0115B6000"),
                id("switch", "0100000000010000"),
                install = {
                    File(it, users).apply { parentFile?.mkdirs() }.writeBytes(SyntheticSaves.edenUsers(user))
                },
            ) { root, games ->
                games.forEach { (of, fill) ->
                    root.fill("$saves/${of.saveId}/save.bin", fill)
                    File(root, "$saves/${of.saveId}/empty").mkdirs()
                }
            }
        val game = "$saves/0100F2C0115B6000"
        assertEquals(setOf("$game/save.bin", "$game/empty"), case.roundTrip())
    }

    @Test
    fun citra() {
        val games =
            id("3ds", "0004000000033500", "00040000/00033500") to id("3ds", "0004000000030800", "00040000/00030800")
        val case =
            Case("citra", games.first, games.second) { root, saves ->
                saves.forEach { (of, fill) ->
                    val data = "$CONSOLE/title/${of.saveId}/data"
                    root.fill("$data/00000001/save.bin", fill)
                    root.fill("$data/00000001.metadata", 0)
                }
            }
        assertEquals(2, case.roundTrip().size)
    }

    @Test
    fun cemu() {
        val account = "mlc01/usr/save/system/act/80000001/account.dat"
        val text = "AccountInstance_20120705\nPersistentId=80000001\nMiiName=0053\n"
        // As sigil gives them for a .wua file: the title ID is the second half, and the letters are small.
        val games = id("wiiu", "1010ec00", "00050000/1010ec00") to id("wiiu", "10101d00", "00050000/10101d00")
        val case =
            Case("cemu", games.first, games.second, install = { it.put(account, text.toByteArray()) }) { root, saves ->
                saves.forEach { (of, fill) ->
                    val folder = "mlc01/usr/save/${of.saveId}/user"
                    root.fill("$folder/80000001/save.dat", fill)
                    root.fill("$folder/common/shared.dat", fill)
                }
            }
        assertEquals(2, case.roundTrip().size)
    }

    @Test
    fun vita3k() {
        val user = "<user id=\"00\" name=\"Player\" />"
        val case =
            Case(
                "vita3k",
                id("psvita", "PCSE00001"),
                id("psvita", "PCSE00002"),
                install = { it.put("ux0/user/00/user.xml", user.toByteArray()) },
            ) { root, saves ->
                saves.forEach { (of, fill) -> root.fill("ux0/user/00/savedata/${of.saveId}/SAVEDATA.BIN", fill) }
            }
        assertEquals(setOf("ux0/user/00/savedata/PCSE00001/SAVEDATA.BIN"), case.roundTrip())
    }

    @Test
    fun xbox360() {
        val player = "E030000012345678"
        val profile = "content/$player/FFFE07D1/00010000/$player/Account"
        listOf("xendroid", "xenia_edge").forEach { layout ->
            val case =
                Case(
                    layout,
                    id("xbox360", "4D5307E6"),
                    id("xbox360", "4D530919"),
                    install = { it.put(profile, ByteArray(ACCOUNT_SIZE)) },
                ) { root, saves ->
                    saves.forEach { (of, fill) ->
                        val folder = "content/$player/${of.saveId}"
                        root.fill("$folder/00000001/SaveGame/data.bin", fill)
                        root.put("$folder/Headers/00000001/SaveGame.header", ByteArray(HEADER_SIZE))
                    }
                }
            assertEquals(2, case.roundTrip().size, layout)
        }
    }

    /** Sigil would give the saves of other games to this one, and say so only afterwards. */
    @Test
    fun aCardOfOtherGamesIsNotRestored() {
        val own =
            OwnSavesRestorer(restorer) { card -> collector.cardIds("", "", card.path) }
        val sharedCard = sharedPs1("psxlab/cards/card1.mcd")
        val case = Case("armsx1", ff7, crash, put = sharedCard)
        val root = File(work, "others").apply { mkdirs() }
        case.put(case, root, mapOf(ff7 to 1, crash to 2))
        case.collect(root, "crash", crash)
        case.collect(root, "ff7")
        val before = File(root, "psxlab/cards/card1.mcd").readBytes()
        val request = RestoreRequest(case.request(root), overwriteLocal = true)
        val refused = assertIs<RestoreResult.Refused>(own.restore(request, File(work, "crash")))
        assertEquals(Refusal.OtherGames, refused.why)
        assertTrue(before.contentEquals(File(root, "psxlab/cards/card1.mcd").readBytes()))
        assertIs<RestoreResult.Restored>(own.restore(request, File(work, "ff7")))
    }

    private val psp = id("psp", "ULUS10041") to id("psp", "ULUS10064")

    private fun pspFolders(root: String): Case.(File, Map<GameIdentity, Byte>) -> Unit =
        { folder, saves ->
            saves.forEach { (of, fill) ->
                val name = "$root/${of.saveId}DATA00"
                // Without the last two it's an installed game's data.
                val sfo =
                    mapOf(
                        "CATEGORY" to "MS",
                        "SAVEDATA_DIRECTORY" to "${of.saveId}DATA00",
                        "SAVEDATA_FILE_LIST" to "DATA.BIN",
                        "SAVEDATA_PARAMS" to "params",
                    )
                SyntheticSfo.write(File(folder, "$name/PARAM.SFO"), sfo)
                folder.fill("$name/DATA.BIN", fill)
            }
        }

    @Test
    fun ppsspp() {
        val alone = Case("ppsspp_standalone", psp.first, psp.second, put = pspFolders("PSP/SAVEDATA"))
        val files = setOf("ULUS10041DATA00/DATA.BIN", "ULUS10041DATA00/PARAM.SFO")
        assertEquals(files.map { "PSP/SAVEDATA/$it" }.toSet(), alone.roundTrip())
    }

    @Test
    fun retroArchPsp() {
        val folder = collector.subdirs("ppsspp").single()
        val core = Case("ppsspp", psp.first, psp.second, put = pspFolders(folder))
        assertEquals(2, core.roundTrip().size)
    }

    private fun File.put(
        path: String,
        bytes: ByteArray,
    ) = File(this, path).apply { parentFile?.mkdirs() }.writeBytes(bytes)

    /** Both games' saves are on the one volume the core keeps for a region, told apart by name. */
    @Test
    fun segaCd() {
        val volume =
            InstrumentationRegistry
                .getInstrumentation()
                .context.assets
                .open("sigil/segacd/scd_U.brm")
                .use { it.readBytes() }
        val case =
            Case("genesis_plus_gx", id("segacd", "G-6005"), id("segacd", "G-6024")) { root, saves ->
                // Each save is one block, in this order, after the block the volume starts with.
                saves.values.forEachIndexed { i, fill -> volume.fill(fill, (i + 1) * 64, (i + 2) * 64) }
                root.put("scd_U.brm", volume)
            }
        assertEquals(1, case.roundTrip().size)
    }

    private val panzer = id("saturn", "MK-81022")
    private val rangers = id("saturn", "MK-81803")

    private fun saturn(saves: Map<GameIdentity, Byte>) =
        saves.mapKeys { (game, _) -> if (game == panzer) "PANDRA_ZWEI" else "B_RANGERS__" }

    @Test
    fun saturnOwnVolumes() {
        val case =
            Case("mednafen_saturn", panzer, rangers) { root, saves ->
                saves.forEach { (of, fill) ->
                    val file = if (of == game) content else "Other (USA)"
                    root.put("$file.srm", SyntheticSaves.saturn(saturn(mapOf(of to fill))))
                }
            }
        assertEquals(setOf("Game (USA).srm"), case.roundTrip())
    }

    @Test
    fun saturnOneVolumeForAll() {
        val size = 4 * 1024 * 1024
        val case =
            Case("yabasanshiro", panzer, rangers) { root, saves ->
                val volume = SyntheticSaves.expanded(SyntheticSaves.saturn(saturn(saves), size))
                root.put("yabasanshiro/backup.bin", volume)
            }
        assertEquals(setOf("yabasanshiro/backup.bin"), case.roundTrip())
    }

    private val gundam = id("dreamcast", "T13301N")
    private val justice = id("dreamcast", "T1219N")

    private fun dreamcast(saves: Map<GameIdentity, Byte>) =
        SyntheticSaves.vmu(saves.mapKeys { (game, _) -> if (game == gundam) "GUNDAM_US_" else "PJUSTICE_" })

    @Test
    fun dreamcastOneUnitForAll() {
        val case = Case("flycast", gundam, justice) { root, saves -> root.put("vmu_save_A1.bin", dreamcast(saves)) }
        assertEquals(setOf("vmu_save_A1.bin"), case.roundTrip())
    }

    @Test
    fun dreamcastOwnUnits() {
        val options = mapOf("reicast_per_content_vmus" to "All VMUs")
        val case =
            Case("flycast", gundam, justice, options) { root, saves ->
                saves.forEach { (of, fill) -> root.put("${of.titleId}.A1.bin", dreamcast(mapOf(of to fill))) }
            }
        assertEquals(setOf("T13301N.A1.bin"), case.roundTrip())
    }

    @Test
    fun flycastOwnUnits() {
        val options = mapOf("PerGameVmu" to "yes")
        val case =
            Case("flycast_standalone", gundam, justice, options) { root, saves ->
                saves.forEach { (of, fill) ->
                    root.put("${of.titleId}_vmu_save_A1.bin", dreamcast(mapOf(of to fill)))
                }
            }
        assertEquals(setOf("T13301N_vmu_save_A1.bin"), case.roundTrip())
    }

    @Test
    fun flycastOneUnitForAll() {
        val case =
            Case("flycast_standalone", gundam, justice, mapOf("PerGameVmu" to "no")) { root, saves ->
                root.put("vmu_save_A1.bin", dreamcast(saves))
            }
        assertEquals(setOf("vmu_save_A1.bin"), case.roundTrip())
    }

    @Test
    fun gopher64() {
        val case =
            Case("mupen64plus_standalone", id("n64", "NSME"), id("n64", "NZLE"), n64 = ::n64) { root, saves ->
                saves.forEach { (of, fill) -> root.put("${n64(of)?.saveName}.sra", n64Sram(fill)) }
            }
        assertEquals(setOf("${n64(case.game).saveName}.sra"), case.roundTrip())
    }

    /** A folder sigil names differently from the emulator would leave its saves out of every sync. */
    @Test
    fun everyDefinitionsSaveFoldersAreKnown() {
        val folders =
            DefinitionLoader
                .loadAll()
                .filterNot { it.perCore }
                .map { it.layout }
                .distinct()
                .associateWith { collector.subdirs(it).toSet() }
        assertEquals(FOLDERS, folders)
    }

    private companion object {
        /** What a US game's save name starts with on a PlayStation card, before its serial. */
        const val SAVE_PREFIX = "BA"

        /** The sizes of an Xbox 360 profile and of a save's header. */
        const val ACCOUNT_SIZE = 0x17C
        const val HEADER_SIZE = 0x148
        val ZEROS = "0".repeat(32)
        val CONSOLE = "sdmc/Nintendo 3DS/$ZEROS/$ZEROS"

        val YUZU = setOf("nand/user/save/0000000000000000", "nand/system/save/8000000000000010/su/avators")

        /** Where each emulator keeps its saves, below the save folder of its definition. */
        val FOLDERS =
            mapOf(
                "aps3e" to setOf("dev_hdd0/home"),
                "armsx1" to setOf("psxlab/cards"),
                "armsx3" to setOf("dev_hdd0/home"),
                "azahar" to setOf("$CONSOLE/title", "$CONSOLE/extdata/00000000"),
                "cemu" to setOf("mlc01/usr/save/00050000", "mlc01/usr/save/00050002", "mlc01/usr/save/system/act"),
                "dolphin_standalone" to setOf("GC", "Wii/title"),
                "duckstation" to setOf("memcards"),
                "citra" to setOf("$CONSOLE/title", "$CONSOLE/extdata/00000000"),
                "citron" to YUZU,
                "eden" to YUZU,
                "lemon" to YUZU,
                // SaveHalla packs the saves of these itself, and melonDS keeps saves in the folder's top.
                "hakux" to emptySet(),
                "x1box" to emptySet(),
                "pico8" to emptySet(),
                "play" to emptySet(),
                "scummvm" to emptySet(),
                "vitanative" to emptySet(),
                "desmume" to emptySet(),
                "libretro" to emptySet(),
                "melonds" to emptySet(),
                "mgba_standalone" to emptySet(),
                "pcsx2_standalone" to setOf("memcards"),
                "peanuts" to setOf("saves"),
                "ppsspp_standalone" to setOf("PSP/SAVEDATA"),
                "flycast_standalone" to emptySet(),
                "mupen64plus_next" to emptySet(),
                "mupen64plus_standalone" to emptySet(),
                "rpcs3" to setOf("dev_hdd0/home"),
                "vita3k" to setOf("ux0/user"),
                "xendroid" to setOf("content"),
                "xenia_edge" to setOf("content"),
            )
    }
}
