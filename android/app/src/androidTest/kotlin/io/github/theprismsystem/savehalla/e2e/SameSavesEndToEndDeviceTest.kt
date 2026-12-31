package io.github.theprismsystem.savehalla.e2e

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.theprismsystem.savehalla.MainActivity
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.share.CopyOutcome
import io.github.theprismsystem.savehalla.core.share.SameSaves
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** Saves that go from the stand-in to a second emulator on the device, through the real helper and sigil. */
@RunWith(AndroidJUnit4::class)
class SameSavesEndToEndDeviceTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val e2e = EndToEnd(rule)
    private val save = "GC/USA/Card A/$SAVE_NAME"

    @After
    fun cleanUp() = e2e.cleanUp()

    private fun second(): ByteArray? = e2e.read("$SECOND_FILES/$save", SECOND_PACKAGE)

    private fun start(
        mode: SyncMode,
        same: Boolean,
    ) {
        e2e.startSyncing(e2e.admin(), mode)
        e2e.shell("mkdir -p $SECOND_FILES/GC/USA")
        e2e.graph.settings.update {
            it.copy(watched = setOf(STAND_IN_PACKAGE, SECOND_PACKAGE), sameSaves = SameSaves(all = same))
        }
    }

    /** What SaveHalla knows of the shared saves, for a failure's message. */
    private fun known() = "${e2e.graph.shared.read()} ${e2e.graph.records.read().games}"

    private fun rommSaves() = e2e.admin().let { it.saves(it.romId(DISC)) }

    @Test
    fun aCloseGivesTheSaveToTheOtherEmulator() {
        ActivityScenario.launch(MainActivity::class.java).use {
            start(SyncMode.BACKUP_ONLY, same = true)
            repeat(2) { round ->
                val played = e2e.playOnce()
                e2e.await("save $round in the second emulator", UPLOAD_TIMEOUT_MS, ::known) {
                    second()?.let(::data)?.contentEquals(data(played)) == true
                }
                e2e.await("save $round in RomM", UPLOAD_TIMEOUT_MS) {
                    val romm = e2e.admin()
                    romm.saves(romm.romId(DISC)).any { data(romm.content(it.getInt("id"))).contentEquals(data(played)) }
                }
            }
        }
    }

    @Test
    fun aSaveIsCopiedOnce() {
        ActivityScenario.launch(MainActivity::class.java).use {
            start(SyncMode.TWO_WAY, same = false)
            val played = e2e.playOnce()
            e2e.await("the save in RomM", UPLOAD_TIMEOUT_MS) { rommSaves().isNotEmpty() }
            val copied =
                runBlocking {
                    e2e.graph.shares.copy(File(e2e.folder, DISC).path, STAND_IN_PACKAGE, listOf(SECOND_PACKAGE))
                }
            assertEquals(mapOf<String, CopyOutcome>(SECOND_PACKAGE to CopyOutcome.Copied), copied)
            assertContentEquals(data(played), second()?.let(::data))
        }
    }
}
