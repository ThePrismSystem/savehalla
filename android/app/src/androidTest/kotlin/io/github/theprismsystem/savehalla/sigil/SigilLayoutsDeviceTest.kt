package io.github.theprismsystem.savehalla.sigil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nendo.sigil.PosixFileAccess
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs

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
        assertEquals(CollectResult.NoSaves, collect("aps3e", sfo, "ps3", root))
    }
}
