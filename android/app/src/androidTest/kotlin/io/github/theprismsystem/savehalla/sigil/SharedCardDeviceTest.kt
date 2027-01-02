package io.github.theprismsystem.savehalla.sigil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nendo.sigil.PosixFileAccess
import com.nendo.sigil.SigilException
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.UnreadableCard
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/**
 * Sigil on a synthetic Dolphin memory card that two games share. It takes one game's save off the
 * card and puts it back without touching the other game's.
 */
@RunWith(AndroidJUnit4::class)
class SharedCardDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val work = File(instrumentation.targetContext.filesDir, "shared-card-test")
    private val saveRoot = File(work, "dolphin")
    private val disc = File(work, "games/SaveHalla Disc (USA).iso")
    private val card = File(saveRoot, CARD)
    private val collector = SigilSaveCollector { PosixFileAccess }
    private val restorer = SigilSaveRestorer { PosixFileAccess }
    private val gshe by lazy { asset("sigil/GC/USA/Card A/01-GSHE-SaveHalla.gci") }
    private val other = SyntheticGcCard.gci("GALE", "01", "other", 7)

    @Before
    fun copyFixtures() {
        work.deleteRecursively()
        disc.parentFile?.mkdirs()
        disc.writeBytes(asset("sigil/games/SaveHalla Disc (USA).iso"))
        card.parentFile?.mkdirs()
        card.writeBytes(SyntheticGcCard.card(listOf(other, gshe)))
    }

    @After
    fun cleanUp() {
        work.deleteRecursively()
    }

    private fun asset(path: String): ByteArray =
        instrumentation.context.assets
            .open(path)
            .use { it.readBytes() }

    private fun request(state: ByteArray? = null): CollectRequest {
        val game = requireNotNull(SigilGameIdentifier().identify(disc.path, "gamecube"))
        return CollectRequest(game, LAYOUT, disc.path, saveRoot.path, emptyList(), OPTIONS, null, state)
    }

    /** The other game's blocks on the card: the first block after the five system blocks. */
    private fun otherBlocks(): ByteArray = card.readBytes().copyOfRange(5 * BLOCK, 6 * BLOCK)

    @Test
    fun cardThatCantBeReadIsAnError() {
        // Read as "no games on it", a pull would write over the card without a safety copy.
        check(card.setReadable(false)) { "Couldn't lock the card" }
        try {
            assertFailsWith<IOException> { collector.cardIds(LAYOUT, saveRoot.path, card.path) }
        } finally {
            card.setReadable(true)
        }
    }

    @Test
    fun damagedCardIsNotRetried() {
        // A damaged card stays damaged: retrying the run would hold up every other game's backup.
        assertIs<UnreadableCard>(SigilCodes.cardFailure("Card A.raw", SigilException.DAMAGED))
        assertIs<IOException>(SigilCodes.cardFailure("Card A.raw", SigilException.IO))
    }

    @Test
    fun cardListsBothGames() {
        assertEquals(listOf("47414C45", "47534845"), collector.cardIds(LAYOUT, saveRoot.path, card.path))
    }

    @Test
    fun collectTakesOnlyThisGamesSaveOffTheCard() {
        val unit = File(work, "unit")
        val collected = assertIs<CollectResult.Collected>(collector.collect(request(), unit))
        assertEquals("01-GSHE-SaveHalla.gci", collected.artifact)
        val taken = unit.readBytes()
        assertEquals(gshe.size, taken.size)
        // The entry's first block is where the save sat on the card. The blocks themselves are the
        // save's.
        assertContentEquals(gshe.copyOfRange(ENTRY, gshe.size), taken.copyOfRange(ENTRY, taken.size))
    }

    @Test
    fun restoreIntoASharedCardKeepsTheOtherGame() {
        val unit = File(work, "unit")
        assertIs<CollectResult.Collected>(collector.collect(request(), unit))
        card.writeBytes(SyntheticGcCard.card(listOf(other)))
        val before = otherBlocks()
        assertIs<RestoreResult.Restored>(restorer.restore(RestoreRequest(request(), overwriteLocal = false), unit))
        assertEquals(listOf("GALE", "GSHE"), SyntheticGcCard.gameCodes(card.readBytes()))
        assertContentEquals(before, otherBlocks())
        assertEquals(CARD_BYTES, card.length())
    }

    @Test
    fun restoreOverAChangeOnTheCardIsAConflict() {
        val unit = File(work, "unit")
        val first = assertIs<CollectResult.Collected>(collector.collect(request(), unit))
        val changed = gshe.copyOf().also { it[it.size - 1] = (it.last() + 1).toByte() }
        card.writeBytes(SyntheticGcCard.card(listOf(other, changed)))
        val edited = card.readBytes()
        assertEquals(
            RestoreResult.Conflict,
            restorer.restore(RestoreRequest(request(first.state), overwriteLocal = false), unit),
        )
        assertContentEquals(edited, card.readBytes())
    }

    /** The cards can be on the SD card while the emulator's folder is one only the helper reads. */
    @Test
    fun aCardMovedOutOfTheSaveRootIsReadWhereItIs() {
        val asked = mutableListOf<String>()
        val routed = SigilSaveCollector { path -> PosixFileAccess.also { asked += path } }
        assertEquals(2, routed.cardIds(LAYOUT, "/data/user/0/org.dolphinemu.dolphinemu/files", card.path).size)
        assertEquals(listOf(card.parent), asked)
    }

    @Test
    fun onlyACardWithoutSavesIsBlank() {
        assertEquals(false, collector.isBlankCard(LAYOUT, saveRoot.path, card.path))
        card.writeBytes(SyntheticGcCard.card(emptyList()))
        assertEquals(true, collector.isBlankCard(LAYOUT, saveRoot.path, card.path))
        assertEquals(false, collector.isBlankCard(LAYOUT, saveRoot.path, disc.path))
    }

    private companion object {
        const val LAYOUT = "dolphin_standalone"
        const val CARD = "GC/MemoryCardA.USA.59.raw"
        const val BLOCK = 0x2000
        const val ENTRY = 64
        const val CARD_BYTES = 64L * BLOCK
        val OPTIONS = mapOf("SlotA" to "1", "MemoryCardSize" to "0")
    }
}
