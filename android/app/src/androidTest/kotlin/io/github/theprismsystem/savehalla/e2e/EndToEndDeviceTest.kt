package io.github.theprismsystem.savehalla.e2e

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.theprismsystem.savehalla.MainActivity
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContentEquals

/** First setup against the RomM test server, then backups of the stand-in's save and state. */
@RunWith(AndroidJUnit4::class)
class EndToEndDeviceTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val e2e = EndToEnd(rule)

    @After
    fun cleanUp() = e2e.cleanUp()

    @Test
    fun closedEmulatorsSavesReachRomm() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            e2e.startSyncing(romm, SyncMode.BACKUP_ONLY)
            e2e.playOnce()

            val slot =
                e2e.graph.settings
                    .read()
                    .let { it.uploadSlot(checkNotNull(it.deviceId)) }
            val (save, state) = e2e.uploaded(romm, romm.romId(DISC), slot)
            e2e.assertRommHolds(romm, save, state)
            e2e.showing(R.string.status_all_in_romm)
        }
    }

    @Test
    fun aSaveFolderTheEmulatorsSettingsNameIsSynced() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            e2e.startSyncing(romm, SyncMode.BACKUP_ONLY)
            // The stand-in's settings, which only the helper can read, name a folder outside its
            // files folder. Its usual folder holds no saves, so a missed setting uploads nothing.
            e2e.playOnce(moved = true)

            val slot =
                e2e.graph.settings
                    .read()
                    .let { it.uploadSlot(checkNotNull(it.deviceId)) }
            val (save, state) = e2e.uploaded(romm, romm.romId(DISC), slot)
            e2e.assertRommHolds(romm, save, state, MOVED)
        }
    }

    @Test
    fun restoringAnOlderVersionSendsItToRomm() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            e2e.startSyncing(romm, SyncMode.BACKUP_ONLY)
            val romId = romm.romId(DISC)
            val slot =
                e2e.graph.settings
                    .read()
                    .let { it.uploadSlot(checkNotNull(it.deviceId)) }
            val inSlot = { romm.saves(romId).filter { it.optString("slot") == slot } }

            val first = e2e.playOnce()
            e2e.await("the first save in RomM", UPLOAD_TIMEOUT_MS) { inSlot().size == 1 }
            e2e.playOnce()
            e2e.await("the second save in RomM", UPLOAD_TIMEOUT_MS) { inSlot().size == 2 }

            val older = hasText(e2e.text(R.string.action_older_saves)) and hasClickAction()
            e2e.await("the game's details") { e2e.exists(older) }
            rule.onNode(older).performScrollTo().performClick()
            val restore = hasText(e2e.text(R.string.versions_restore)) and hasClickAction()
            e2e.await("both versions") { rule.onAllNodes(restore).fetchSemanticsNodes().size == 2 }
            // Newest first, so the older version is the second.
            rule.onAllNodes(restore)[1].performClick()
            e2e.click(hasText(e2e.text(R.string.versions_restore)) and hasAnyAncestor(isDialog()))
            e2e.showing(R.string.versions_restored)
            assertContentEquals(data(first), e2e.read(SAVE)?.let(::data))

            // Sigil writes the card's directory entry itself, so RomM keeps the restored save as a
            // third version, whose data is the first one's.
            e2e.await("the restored version as RomM's newest", UPLOAD_TIMEOUT_MS) {
                val newest = inSlot().maxWith(compareBy({ it.getString("updated_at") }, { it.getInt("id") }))
                data(romm.content(newest.getInt("id"))).contentEquals(data(first))
            }
        }
    }
}
