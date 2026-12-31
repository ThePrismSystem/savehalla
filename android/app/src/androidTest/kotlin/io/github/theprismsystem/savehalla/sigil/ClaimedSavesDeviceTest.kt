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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Sigil on a Sega CD volume with the saves of two games it doesn't know, which the player tells apart. */
@RunWith(AndroidJUnit4::class)
class ClaimedSavesDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val work = File(instrumentation.targetContext.filesDir, "claimed-saves-test")
    private val volume = File(work, "scd_U.brm")
    private val unit = File(work, "unit")
    private val collector = SigilSaveCollector { PosixFileAccess }
    private val first = GameIdentity("segacd", "T-00001", "T-00001", "T-00001", 0)
    private val second = GameIdentity("segacd", "T-00002", "T-00002", "T-00002", 0)

    @Before
    fun copyVolume() {
        work.deleteRecursively()
        work.mkdirs()
        val bytes =
            instrumentation.context.assets
                .open("sigil/segacd/scd_U.brm")
                .use { it.readBytes() }
        volume.writeBytes(bytes)
    }

    @After
    fun cleanUp() {
        work.deleteRecursively()
    }

    private fun request(
        game: GameIdentity,
        claimed: List<String>,
        state: ByteArray?,
    ) = CollectRequest(
        game,
        "genesis_plus_gx",
        "${work.path}/${game.titleId} (USA).chd",
        work.path,
        listOf("scd_U.brm"),
        emptyMap(),
        null,
        state,
        claimed = claimed,
    )

    private fun collect(
        game: GameIdentity,
        claimed: List<String> = emptyList(),
        state: ByteArray? = null,
    ) = collector.collect(request(game, claimed, state), unit)

    @Test
    fun aSaveGoesWithTheGameThePlayerGaveItTo() {
        val names = assertIs<CollectResult.NoSaves>(collect(first)).unowned
        assertEquals(2, names.size)
        val given = assertIs<CollectResult.Collected>(collect(first, names.take(1)))
        assertEquals(names.drop(1), given.unowned)

        // The player corrects the answer, and the save moves.
        val moved = assertIs<CollectResult.Collected>(collect(second, names.take(1), given.state))
        assertEquals(given.contentHash, moved.contentHash)
        assertEquals(names.drop(1), assertIs<CollectResult.NoSaves>(collect(first, state = moved.state)).unowned)
    }

    @Test
    fun aGivenSaveComesBackAndTheOtherStays() {
        val names = assertIs<CollectResult.NoSaves>(collect(first)).unowned
        val given = assertIs<CollectResult.Collected>(collect(first, names.take(1)))
        val others = assertIs<CollectResult.Collected>(collect(second, names.drop(1))).contentHash
        val before = volume.readBytes()
        // The game overwrote its save, in the volume's second block.
        volume.writeBytes(before.copyOf().also { it.fill(7, BLOCK, 2 * BLOCK) })
        val played = assertIs<CollectResult.Collected>(collect(first, names.take(1), given.state))
        volume.writeBytes(before)
        val restore = RestoreRequest(request(first, names.take(1), null), overwriteLocal = true)
        assertIs<RestoreResult.Restored>(SigilSaveRestorer { PosixFileAccess }.restore(restore, unit))
        val after = assertIs<CollectResult.Collected>(collect(first, names.take(1)))
        assertEquals(played.contentHash, after.contentHash)
        // The card can hold them in another order now.
        assertEquals(others, assertIs<CollectResult.Collected>(collect(second, names.drop(1))).contentHash)
    }

    private companion object {
        const val BLOCK = 64
    }
}
