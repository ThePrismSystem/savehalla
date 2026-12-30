package io.github.theprismsystem.savehalla.core.backup
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.entry
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gale
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.snapshot
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.target
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlin.test.Test
import kotlin.test.assertEquals

class SaveLocatorTest {
    private val probed = mutableListOf<String>()

    private fun noCards(path: String): List<String> {
        probed += path
        return emptyList()
    }

    @Test
    fun gciNamedByTheGameIsItsOwn() {
        val located =
            SaveLocator.locate(
                listOf(gshe, gale),
                snapshot(
                    entry("GC/USA/Card A/01-GSHE-SaveHalla.gci"),
                    entry("GC/USA/Card A/8P-GALE-Melee.gci"),
                    entry("Config/Dolphin.ini"),
                ),
                ::noCards,
            )
        assertEquals(listOf("GC/USA/Card A/01-GSHE-SaveHalla.gci"), located[gshe.game.path])
        assertEquals(listOf("GC/USA/Card A/8P-GALE-Melee.gci"), located[gale.game.path])
        assertEquals(emptyList(), probed)
    }

    @Test
    fun folderSavesMatchTheirSaveId() {
        val switch = target("/g/totk.nsp", 3, "0100F2C0115B6000", "0100F2C0115B6000", "switch")
        val n3ds = target("/g/zelda.3ds", 4, "0004000000033500", "00040000/00033500", "3ds")
        val psp = target("/g/mgs.iso", 5, "ULUS10064", "ULUS10064", "psp")
        val switchSave = "nand/user/save/0000000000000000/A1B2/0100F2C0115B6000/progress.sav"
        val n3dsSave = "sdmc/Nintendo 3DS/${"0".repeat(
            32,
        )}/${"0".repeat(32)}/title/00040000/00033500/data/00000001/save.bin"
        val pspSave = "PSP/SAVEDATA/ULUS10064DATA00/DATA.BIN"
        val located =
            SaveLocator.locate(
                listOf(switch, n3ds, psp),
                snapshot(entry(switchSave), entry(n3dsSave), entry(pspSave)),
                ::noCards,
            )
        assertEquals(listOf(switchSave), located[switch.game.path])
        assertEquals(listOf(n3dsSave), located[n3ds.game.path])
        assertEquals(listOf(pspSave), located[psp.game.path])
    }

    @Test
    fun extdataIsPartOfA3dsSave() {
        val n3ds = target("/g/xy.3ds", 4, "0004000000055D00", "00040000/00055d00", "3ds")
        val other = target("/g/zelda.3ds", 5, "0004000000033500", "00040000/00033500", "3ds")
        val sd = "sdmc/Nintendo 3DS/${"0".repeat(32)}/${"0".repeat(32)}"
        val extdata = "$sd/extdata/00000000/0000055D/00000000/00000001"
        val located =
            SaveLocator.locate(
                listOf(n3ds, other),
                snapshot(entry("$sd/title/00040000/00055d00/data/00000001/main"), entry(extdata)),
                ::noCards,
            )
        assertEquals(2, located[n3ds.game.path]?.size)
        assertEquals(emptyList(), located[other.game.path])
    }

    @Test
    fun cardsBelongToTheGamesOnThem() {
        val ico = target("/g/ico.iso", 6, "SCUS-97113", "BASCUS-97113", "ps2")
        val other = target("/g/other.iso", 7, "SLUS-20001", "BASLUS-20001", "ps2")
        val cards =
            mapOf(
                "memcards/Mcd001.ps2" to listOf("SCUS-97113"),
                "memcards/Mcd002.ps2" to listOf("SCUS-97113", "SLUS-99999"),
            )
        val located =
            SaveLocator.locate(
                listOf(ico, other),
                snapshot(entry("memcards/Mcd001.ps2"), entry("memcards/Mcd002.ps2")),
            ) {
                cards.getValue(it)
            }
        assertEquals(listOf("memcards/Mcd001.ps2", "memcards/Mcd002.ps2"), located[ico.game.path])
        assertEquals(emptyList(), located[other.game.path])
    }

    @Test
    fun rawGameCubeCardIsReadForIds() {
        val located = SaveLocator.locate(listOf(gshe), snapshot(entry("GC/MemoryCardA.USA.raw"))) { listOf("47534845") }
        assertEquals(listOf("GC/MemoryCardA.USA.raw"), located[gshe.game.path])
    }

    @Test
    fun cardThatCannotBeReadHoldsNoGame() {
        val located = SaveLocator.locate(listOf(gshe), snapshot(entry("GC/MemoryCardA.USA.raw")), ::noCards)
        assertEquals(emptyList(), located[gshe.game.path])
        assertEquals(listOf("GC/MemoryCardA.USA.raw"), probed)
    }

    @Test
    fun shortOrMissingIdsMatchNothing() {
        val gba = target("/g/a.gba", 8, "", "", "gba")
        val located = SaveLocator.locate(listOf(gba), snapshot(entry("saves/a.sav")), ::noCards)
        assertEquals(emptyList(), located[gba.game.path])
    }

    @Test
    fun directoriesAreNotSaves() {
        val folder = SaveSnapshot(mapOf("GC/GSHE" to FileEntry("GC/GSHE", true, 0, 1)))
        assertEquals(emptyList(), SaveLocator.locate(listOf(gshe), folder, ::noCards)[gshe.game.path])
    }

    @Test
    fun savesBesideTheGameLeaveTheGameAndItsTracksOut() {
        val dir =
            kotlin.io.path
                .createTempDirectory("stem")
                .toFile()
        try {
            java.io.File(dir, "Quest.cue").writeText("FILE \"Quest.bin\" BINARY\n  TRACK 01 MODE2/2352\n")
            java.io.File(dir, "Quest.bin").writeText("track")
            val game = LocalGame("${dir.path}/Quest.cue", 10, 1, "psx", null, null)
            val files = listOf("roms/Quest.cue", "roms/Quest.bin", "roms/Quest.srm", "roms/Quest.1.mcr")
            val snapshot = SaveSnapshot(files.associateWith { FileEntry(it, false, 1, 1) })
            assertEquals(
                mapOf(game.path to listOf("roms/Quest.1.mcr", "roms/Quest.srm")),
                SaveLocator.locateByStem(listOf(GameTarget(game, 1, game.path)), snapshot, "roms"),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aLongerNameIsAnotherGames() {
        val game = LocalGame("/roms/Quest.gba", 10, 1, "gba", null, null)
        val files = listOf("s/Quest.v2.srm", "s/Quest.srm", "s/Quest.rtc", "s/Quest.A1.bin", "s/Quest.txt", "s/Quest.")
        val snapshot = SaveSnapshot(files.associateWith { FileEntry(it, false, 1, 1) })
        assertEquals(
            mapOf(game.path to listOf("s/Quest.A1.bin", "s/Quest.rtc", "s/Quest.srm")),
            SaveLocator.locateByStem(listOf(GameTarget(game, 1, game.path)), snapshot, "s"),
        )
    }

    @Test
    fun aPlaylistIsLeftOutOfItsOwnSaves() {
        val game = LocalGame("/roms/Saga.m3u", 10, 1, "psx", null, null)
        val snapshot =
            SaveSnapshot(listOf("roms/Saga.m3u", "roms/Saga.srm").associateWith { FileEntry(it, false, 1, 1) })
        assertEquals(
            mapOf(game.path to listOf("roms/Saga.srm")),
            SaveLocator.locateByStem(listOf(GameTarget(game, 1, game.path)), snapshot, "roms"),
        )
    }

    @Test
    fun onlyWhatSitsWhereEmulatorsKeepSavesIsASaveFile() {
        val saves =
            listOf(
                "nand/user/save/0000000000000000/1/0100A/save.dat",
                "mlc01/usr/save/00050000/10101010/user/80000001/game.sav",
                "saves/0100A/save.dat",
                "dev_hdd0/home/00000001/savedata/BLUS31426/PARAM.SFO",
                "PSP/SAVEDATA/ULUS10041/DATA.BIN",
                "Wii/title/00010000/52534245/data/banner.bin",
                "content/0000/4D530002/00000001/save",
                "GC/USA/Card A/01-GSHE-Save.gci",
            )
        assertEquals(saves, saves.filter(SaveLocator::isSaveFile))
        val others =
            listOf(
                "dev_hdd0/game/BLUS31426/USRDIR/data/level.pak",
                "Wii/title/00010000/52534245/content/title.tmd",
                "content/0000/4D530002/000B0000/update",
                "GC/USA/Card A/MemoryCardA.USA.raw",
            )
        assertEquals(emptyList(), others.filter(SaveLocator::isSaveFile))
    }
}
