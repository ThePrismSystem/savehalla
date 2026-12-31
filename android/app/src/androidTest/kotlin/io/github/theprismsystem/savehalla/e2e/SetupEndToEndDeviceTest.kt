package io.github.theprismsystem.savehalla.e2e

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.MainActivity
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.ui.games.WhichGameViewModel
import io.github.theprismsystem.savehalla.work.UploadGamesWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.URI
import java.util.UUID
import kotlin.test.assertEquals

/** Sign-in RomM turns down, a game RomM lacks, and a disc RomM has two games for. */
@RunWith(AndroidJUnit4::class)
class SetupEndToEndDeviceTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val e2e = EndToEnd(rule)

    @After
    fun cleanUp() = e2e.cleanUp()

    @Test
    fun deniedSignInKeepsNoTokenAndStartsOver() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            romm.deny(e2e.startSetup(romm))
            e2e.showing(R.string.device_code_denied)
            assertNull(e2e.graph.account.token())
            assertNull(
                e2e.graph.settings
                    .read()
                    .signedIn,
            )

            e2e.click(hasText(e2e.text(R.string.action_try_again)) and hasClickAction())
            // Back on the address step, with the address kept.
            val host = checkNotNull(URI(romm.server).authority)
            e2e.await("the address step") { e2e.exists(hasSetTextAction() and hasText(host, substring = true)) }
        }
    }

    @Test
    fun aGameRommLacksIsUploaded() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            e2e.startSyncing(romm, SyncMode.BACKUP_ONLY, uploadGames = true)
            val name = "SaveHalla Upload ${UUID.randomUUID().toString().take(ID_CHARS)} (USA).iso"
            // A game ID RomM has no game for, or the disc would be one of RomM's two test discs.
            val bytes = variant(e2e.disc, name).also { OTHER_GAME_ID.toByteArray().copyInto(it) }
            val game = File(e2e.folder, name).apply { writeBytes(bytes) }
            // An emulator's sync lists the games folder once a day, as the next one does here. The
            // upload work then sends what RomM lacks.
            e2e.graph.times.update { it.copy(libraryMs = 0) }
            e2e.playOnce()
            // Only a game with a save is sent, so this one gets a state among the stand-in's.
            e2e.shell("cp $STATE_FILE ${STATE_FILE.replace("GSHE01", OTHER_GAME_ID)}")
            e2e.playOnce()
            e2e.await("the game with a save in the library") {
                e2e.graph.library
                    .read()
                    .games
                    .any { it.path == game.path && it.savedIn.isNotEmpty() }
            }
            // The emulator can lose its Wi-Fi during the run. Mobile data is metered, so uploads would wait.
            e2e.useWifi()
            UploadGamesWorker.schedule(e2e.app)

            var rom: JSONObject? = null
            try {
                e2e.await("the game in RomM", UPLOAD_TIMEOUT_MS, ::gameUploads) {
                    rom = romm.rom(name)
                    rom != null
                }
                assertEquals(FileHasher.hash(game).md5, rom?.getString("md5_hash"))
                e2e.await("RomM to have scanned for it") {
                    e2e.graph.uploads
                        .read()
                        .games[game.path]
                        ?.waitingForScan == false
                }
            } finally {
                rom?.let { romm.deleteRom(it.getInt("id")) }
            }
        }
    }

    /** The upload jobs and what the app noted of its uploads. */
    private fun gameUploads(): String {
        val jobs =
            WorkManager
                .getInstance(e2e.app)
                .getWorkInfosByTag(UploadGamesWorker::class.java.name)
                .get()
                .map { "${it.state} after ${it.runAttemptCount} tries" }
        return "$jobs, metered: ${e2e.metered} ${e2e.graph.uploads.read()}"
    }

    @Test
    fun aDiscRommHasTwoGamesForIsAskedAbout() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            // Neither of RomM's discs has this copy's hash, and both have its name and game ID.
            e2e.startSyncing(romm, SyncMode.BACKUP_ONLY, disc = variant(e2e.disc, "which game"))
            val game = File(e2e.folder, DISC).path
            e2e.playOnce()
            e2e.await("the question of which game", UPLOAD_TIMEOUT_MS) {
                e2e.graph.pending
                    .read()
                    .emulatorOf(game) == STAND_IN_PACKAGE
            }

            val picked = romm.romId(REV_1)
            val model = WhichGameViewModel(e2e.app)
            model.open(game)
            val asked = runBlocking { withTimeout(ASK_TIMEOUT_MS) { model.state.first { it != null } } }
            assertEquals(setOf(romm.romId(DISC), picked), asked?.candidates?.map { it.romId }?.toSet())
            model.answer(picked)

            val slot =
                e2e.graph.settings
                    .read()
                    .let { it.uploadSlot(checkNotNull(it.deviceId)) }
            e2e.await("the save under the picked game", UPLOAD_TIMEOUT_MS) {
                romm.saves(picked).any { it.optString("slot") == slot }
            }
            assertEquals(emptyList(), romm.saves(romm.romId(DISC)).filter { it.optString("slot") == slot })
        }
    }

    private companion object {
        const val ID_CHARS = 8
        const val OTHER_GAME_ID = "GSUE01"
        const val ASK_TIMEOUT_MS = 10_000L
    }
}
