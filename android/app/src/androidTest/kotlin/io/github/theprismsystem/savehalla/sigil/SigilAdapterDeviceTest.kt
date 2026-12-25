package io.github.theprismsystem.savehalla.sigil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nendo.sigil.PosixFileAccess
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sigil on synthetic GameCube files in the app's own folder, read without root. */
@RunWith(AndroidJUnit4::class)
class SigilAdapterDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val work = File(instrumentation.targetContext.filesDir, "sigil-test")
    private val saveRoot = File(work, "dolphin")
    private val disc = File(work, "games/SaveHalla Disc (USA).iso")
    private val gci = File(saveRoot, "GC/USA/Card A/01-GSHE-SaveHalla.gci")
    private val collector = SigilSaveCollector { PosixFileAccess }
    private val restorer = SigilSaveRestorer { PosixFileAccess }

    @Before
    fun copyFixtures() {
        work.deleteRecursively()
        copy("sigil/games/SaveHalla Disc (USA).iso", disc)
        copy("sigil/GC/USA/Card A/01-GSHE-SaveHalla.gci", gci)
    }

    @After
    fun cleanUp() {
        work.deleteRecursively()
    }

    private fun copy(
        asset: String,
        to: File,
    ) {
        to.parentFile?.mkdirs()
        instrumentation.context.assets
            .open(asset)
            .use { input -> to.outputStream().use { input.copyTo(it) } }
    }

    private fun game(): GameIdentity = requireNotNull(SigilGameIdentifier().identify(disc.path, "gamecube"))

    private fun request(
        game: GameIdentity,
        state: ByteArray? = null,
    ) = CollectRequest(game, LAYOUT, disc.path, saveRoot.path, emptyList(), OPTIONS, null, state)

    @Test
    fun identifiesSyntheticGameCubeHeader() {
        val game = game()
        assertEquals("gamecube", game.platform)
        assertEquals("47534845", game.titleId)
        assertEquals("GSHE", game.saveId)
    }

    @Test
    fun collectNamesTheGci() {
        val collected = assertIs<CollectResult.Collected>(collector.collect(request(game()), File(work, "unit")))
        assertEquals("01-GSHE-SaveHalla.gci", collected.artifact)
        assertEquals(gci.length(), collected.size)
    }

    @Test
    fun collectsAUnitWithHashes() {
        val unit = File(work, "unit")
        val collected = assertIs<CollectResult.Collected>(collector.collect(request(game()), unit))
        assertEquals("01-GSHE-SaveHalla.gci", collected.artifact)
        // RomM's hash of a file that isn't a zip, which two-way compares with what RomM lists.
        assertEquals(FileHasher.hash(unit).md5, collected.contentHash)
        assertTrue(collected.identityHash.isNotEmpty())
        assertEquals(SaveChange.CHANGED, collected.change)
        assertEquals(unit.length(), collected.size)
    }

    @Test
    fun secondCollectWithStateIsUnchanged() {
        val first = assertIs<CollectResult.Collected>(collector.collect(request(game()), File(work, "first")))
        val second =
            assertIs<CollectResult.Collected>(collector.collect(request(game(), first.state), File(work, "second")))
        assertEquals(SaveChange.UNCHANGED, second.change)
        assertEquals(first.identityHash, second.identityHash)
    }

    @Test
    fun collectedUnitRestoresTheSameFiles() {
        val unit = File(work, "unit")
        val first = assertIs<CollectResult.Collected>(collector.collect(request(game()), unit))
        val original = gci.readBytes()
        edit()
        val noted = mutableListOf<String>()
        val request = RestoreRequest(request(game(), first.state), overwriteLocal = true) { noted += it }
        val restored = assertIs<RestoreResult.Restored>(restorer.restore(request, unit))
        assertContentEquals(original, gci.readBytes())
        // Told of the write, SaveHalla can undo a restore that stops partway.
        assertTrue(gci.path in noted, noted.toString())
        assertEquals(first.contentHash, restored.contentHash)
    }

    @Test
    fun collectRightAfterARestoreIsUnchanged() {
        val theirs = File(work, "theirs")
        assertIs<CollectResult.Collected>(collector.collect(request(game()), theirs))
        edit()
        val mine = assertIs<CollectResult.Collected>(collector.collect(request(game()), File(work, "mine")))
        val restored =
            assertIs<RestoreResult.Restored>(
                restorer.restore(RestoreRequest(request(game(), mine.state), overwriteLocal = true), theirs),
            )
        val after =
            assertIs<CollectResult.Collected>(collector.collect(request(game(), restored.state), File(work, "after")))
        assertEquals(SaveChange.UNCHANGED, after.change)
    }

    @Test
    fun restoreOverAChangeSinceTheLastSyncIsAConflict() {
        val unit = File(work, "unit")
        val first = assertIs<CollectResult.Collected>(collector.collect(request(game()), unit))
        edit()
        val edited = gci.readBytes()
        assertEquals(
            RestoreResult.Conflict,
            restorer.restore(RestoreRequest(request(game(), first.state), overwriteLocal = false), unit),
        )
        assertContentEquals(edited, gci.readBytes())
    }

    private fun edit() {
        RandomAccessFile(gci, "rw").use {
            it.seek(GCI_DATA)
            it.write("a different save".toByteArray())
        }
    }

    @Test
    fun collectAfterEditIsChanged() {
        val first = assertIs<CollectResult.Collected>(collector.collect(request(game()), File(work, "first")))
        RandomAccessFile(gci, "rw").use {
            it.seek(GCI_DATA)
            it.write("a different save".toByteArray())
        }
        val second =
            assertIs<CollectResult.Collected>(collector.collect(request(game(), first.state), File(work, "second")))
        assertEquals(SaveChange.CHANGED, second.change)
        // Two-way tells the edit apart by this hash.
        assertNotEquals(first.contentHash, second.contentHash)
    }

    @Test
    fun fileThatIsNotACardHasNoIds() {
        assertEquals(emptyList(), collector.cardIds(LAYOUT, saveRoot.path, disc.path))
    }

    @Test
    fun noSavesForOtherGame() {
        val other = GameIdentity("gamecube", "47414C45", "GALE", "GALE", 0)
        assertEquals(CollectResult.NoSaves, collector.collect(request(other), File(work, "unit")))
    }

    /** A core that closes after the restore can write back the save it held. */
    @Test
    fun theSaveARestoreReplacedIsNoChangeOfThePlayers() {
        val theirs = File(work, "theirs")
        assertIs<CollectResult.Collected>(collector.collect(request(game()), theirs))
        edit()
        val before = gci.readBytes()
        val mine = assertIs<CollectResult.Collected>(collector.collect(request(game()), File(work, "mine")))
        val restore = RestoreRequest(request(game(), mine.state), overwriteLocal = true)
        val restored = assertIs<RestoreResult.Restored>(restorer.restore(restore, theirs))
        gci.writeBytes(before)
        val after = collector.collect(request(game(), restored.state), File(work, "after"))
        assertEquals(SaveChange.RESTORE_UNDONE, assertIs<CollectResult.Collected>(after).change)
    }

    @Test
    fun aFileThatCantBeReadIsNoUnknownGame() {
        assertFailsWith<IOException> { SigilGameIdentifier().identify("${disc.path}.gone", "gamecube") }
        val text = File(disc.parentFile, "notes.iso").apply { writeText("not a disc") }
        assertNull(SigilGameIdentifier().identify(text.path, "gamecube"))
    }

    /** Sigil reports a file too short for a system's format the way it reports one it can't read. */
    @Test
    fun aDiscOfAnotherSystemIsNoUnreadableFile() {
        val definitions = DefinitionLoader.loadAll()
        definitions.flatMap { it.platforms }.distinct().forEach { SigilGameIdentifier().identify(disc.path, it) }
        val scanned =
            LibraryScanner(
                definitions,
                SigilGameIdentifier(),
            ).scan(listOf(disc.parentFile!!), LibraryIndex(emptyList()))
        assertEquals(emptySet(), scanned.unavailable)
    }

    private companion object {
        const val LAYOUT = "dolphin_standalone"
        val OPTIONS = mapOf("SlotA" to "8")
        const val GCI_DATA = 0x40L
    }
}
