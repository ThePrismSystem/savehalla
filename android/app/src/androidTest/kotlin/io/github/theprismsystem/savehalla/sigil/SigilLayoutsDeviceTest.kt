package io.github.theprismsystem.savehalla.sigil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nendo.sigil.PosixFileAccess
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Sigil's layouts for the emulators added after the first seven, on synthetic games and saves. */
@RunWith(AndroidJUnit4::class)
class SigilLayoutsDeviceTest {
    private val work = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "sigil-layouts")
    private val collector = SigilSaveCollector { PosixFileAccess }

    @After
    fun cleanUp() {
        work.deleteRecursively()
    }

    private fun save(file: File) = file.apply { parentFile?.mkdirs() }.writeText("save of ${file.parentFile?.name}")

    /** The user RPCS3 forks keep, hardcoded as 00000001, with the file that lists it. */
    private fun user(root: File) =
        File(root, "dev_hdd0/home/00000001/localusername").apply { parentFile?.mkdirs() }.writeText("User")

    private fun collect(
        layout: String,
        content: File,
        platform: String,
        saveRoot: File,
    ): CollectResult {
        val game = requireNotNull(SigilGameIdentifier().identify(content.path, platform))
        val request =
            CollectRequest(game, layout, content.parentFile!!.path, saveRoot.path, emptyList(), emptyMap(), null, null)
        return collector.collect(request, File(work, "unit-$layout"))
    }

    @Test
    fun vita3kCollectsTheDefaultUsersSave() {
        val root = File(work, "vita")
        val sfo = File(root, "ux0/app/PCSE00001/sce_sys/param.sfo")
        SyntheticSfo.write(sfo, mapOf("TITLE_ID" to "PCSE00001", "CATEGORY" to "gd", "TITLE" to "SaveHalla Test"))
        val identity = requireNotNull(SigilGameIdentifier().identify(sfo.path, "psvita"))
        assertEquals("PCSE00001", identity.titleId)
        File(
            root,
            "ux0/user/00/user.xml",
        ).apply { parentFile?.mkdirs() }.writeText("<user id=\"00\" name=\"SaveHalla\" />")
        save(File(root, "ux0/user/00/savedata/PCSE00001/SAVEDATA.BIN"))
        assertIs<CollectResult.Collected>(collect("vita3k", sfo, "psvita", root))
    }

    @Test
    fun aps3eCollectsSavesStartingWithTheTitleId() {
        val root = File(work, "aps3e/config")
        val sfo = File(root, "dev_hdd0/game/BLUS31426/PARAM.SFO")
        SyntheticSfo.write(sfo, mapOf("TITLE_ID" to "BLUS31426", "CATEGORY" to "HG", "TITLE" to "SaveHalla Test"))
        assertEquals("BLUS31426", SigilGameIdentifier().identify(sfo.path, "ps3")?.titleId)
        user(root)
        save(File(root, "dev_hdd0/home/00000001/savedata/BLUS31426-SAVE00/SAVE.DAT"))
        assertIs<CollectResult.Collected>(collect("aps3e", sfo, "ps3", root))
    }

    @Test
    fun armsx3UsesTheSameTree() {
        val root = File(work, "armsx3/config")
        val sfo = File(root, "dev_hdd0/game/BLUS31426/PARAM.SFO")
        SyntheticSfo.write(sfo, mapOf("TITLE_ID" to "BLUS31426", "CATEGORY" to "HG", "TITLE" to "SaveHalla Test"))
        user(root)
        save(File(root, "dev_hdd0/home/00000001/savedata/BLUS31426-SAVE00/SAVE.DAT"))
        assertIs<CollectResult.Collected>(collect("armsx3", sfo, "ps3", root))
    }

    @Test
    fun ps3GameWithoutASaveHasNone() {
        val root = File(work, "aps3e-empty/config")
        val sfo = File(root, "dev_hdd0/game/BLUS31426/PARAM.SFO")
        SyntheticSfo.write(sfo, mapOf("TITLE_ID" to "BLUS31426", "CATEGORY" to "HG", "TITLE" to "SaveHalla Test"))
        user(root)
        File(root, "dev_hdd0/home/00000001/savedata").mkdirs()
        assertEquals(CollectResult.NoSaves(), collect("aps3e", sfo, "ps3", root))
    }

    /** Collects for [game], told rather than read, as these systems' game files are too large to fake here. */
    private fun collectAs(
        layout: String,
        game: GameIdentity,
        saveRoot: File,
    ): CollectResult {
        val request = CollectRequest(game, layout, saveRoot.path, saveRoot.path, emptyList(), emptyMap(), null, null)
        return collector.collect(request, File(work, "unit-$layout"))
    }

    @Test
    fun cemuCollectsTheAccountSave() {
        val root = File(work, "cemu")
        File(root, "mlc01/usr/save/system/act/80000001/account.dat")
            .apply { parentFile?.mkdirs() }
            .writeText("AccountInstance_20120705\nPersistentId=80000001\nMiiName=0053\n")
        save(File(root, "mlc01/usr/save/00050000/1010ec00/user/80000001/save.dat"))
        val game = GameIdentity("wiiu", "1010ec00", "00050000/1010ec00", "000500001010ec00", 0)
        assertIs<CollectResult.Collected>(collectAs("cemu", game, root))
    }

    @Test
    fun xendroidCollectsTheProfilesSave() {
        val root = File(work, "compose")
        val xuid = "E030000012345678"
        File(root, "content/$xuid/FFFE07D1/00010000/$xuid/Account")
            .apply {
                parentFile?.mkdirs()
            }.writeBytes(ByteArray(ACCOUNT))
        save(File(root, "content/$xuid/4D5307DC/00000001/SaveGame/data.bin"))
        File(root, "content/$xuid/4D5307DC/Headers/00000001/SaveGame")
            .apply {
                parentFile?.mkdirs()
            }.writeBytes(ByteArray(HEADER))
        val game = GameIdentity("xbox360", "4D5307DC", "4D5307DC", "4D5307DC", 0)
        assertIs<CollectResult.Collected>(collectAs("xendroid", game, root))
    }

    @Test
    fun peanutsLeavesItsWorkCopyOut() {
        val root = File(work, "peanuts")
        save(File(root, "saves/0100000000010000/save.bin"))
        save(File(root, "saves/0100000000010000/option.bin"))
        File(root, "saves/0100000000010000.work/save.bin").apply { parentFile?.mkdirs() }.writeText("half written")
        val game = GameIdentity("switch", "0100000000010000", "0100000000010000", "0100000000010000", 0)
        assertIs<CollectResult.Collected>(collectAs("peanuts", game, root))
        val names =
            java.util.zip
                .ZipFile(File(work, "unit-peanuts"))
                .use { zip -> zip.entries().toList().map { it.name } }
        assertEquals(2, names.size, names.toString())
        assertTrue(names.none { ".work" in it }, names.toString())
    }

    @Test
    fun peanutsReadsAndRestoresAGamesPickedFolder() {
        val id = "0100000000010000"
        val root = File(work, "peanuts").apply { mkdirs() }
        val picked = File(work, "sd/zelda")
        save(File(picked, "save.bin"))
        val game = GameIdentity("switch", id, id, id, 0)
        val redirects = mapOf("saves/$id" to picked.path, "saves/${id}_device" to "${picked.path}_device")
        val request =
            CollectRequest(game, "peanuts", root.path, root.path, emptyList(), emptyMap(), null, null, redirects)
        val unit = File(work, "unit-picked")
        val collected = assertIs<CollectResult.Collected>(collector.collect(request, unit))

        File(picked, "save.bin").delete()
        val restored =
            SigilSaveRestorer { PosixFileAccess }
                .restore(RestoreRequest(request.copy(state = collected.state), overwriteLocal = true), unit)

        assertIs<RestoreResult.Restored>(restored)
        assertEquals("save of zelda", File(picked, "save.bin").readText())
        assertTrue(!File(root, "saves").exists())
    }

    @Test
    fun peanutsCollectsTheFirstUsersSave() {
        val root = File(work, "peanuts")
        save(File(root, "saves/0100000000010000/save.bin"))
        val game = GameIdentity("switch", "0100000000010000", "0100000000010000", "0100000000010000", 0)
        assertIs<CollectResult.Collected>(collectAs("peanuts", game, root))
    }

    @Test
    fun libretroCoresCollectCartSavesNamedAfterTheRom() {
        val cores =
            mapOf(
                "gb" to "gambatte",
                "gbc" to "gambatte",
                "gba" to "mgba",
                "n64" to "mupen64plus_next",
                "genesis" to "genesis_plus_gx",
                "sms" to "genesis_plus_gx",
                "gamegear" to "genesis_plus_gx",
                "32x" to "picodrive",
                "nds" to "melonds",
            )
        val results =
            cores
                .map { (platform, core) ->
                    val root = File(work, "ra-$platform/saves/$core")
                    val extension = if (core == "melonds") "sav" else "srm"
                    File(
                        root,
                        "Some Game (USA).$extension",
                    ).apply { parentFile?.mkdirs() }.writeText("ram of $platform")
                    val content = File(work, "roms/$platform/Some Game (USA).rom")
                    val game = GameIdentity(platform, "Some Game (USA)", "Some Game (USA)", "Some Game (USA)", 0)
                    val request =
                        CollectRequest(game, core, content.path, root.path, emptyList(), emptyMap(), null, null)
                    platform to collector.collect(request, File(work, "unit-$platform"))
                }.toMap()
        assertEquals(emptyMap(), results.filterValues { it !is CollectResult.Collected })
    }

    private companion object {
        const val ACCOUNT = 0x17C
        const val HEADER = 0xA000
    }
}
