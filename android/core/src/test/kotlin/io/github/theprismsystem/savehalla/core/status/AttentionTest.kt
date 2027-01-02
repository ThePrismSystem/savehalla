package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.launch.LaunchOffer
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.SameSaves
import io.github.theprismsystem.savehalla.core.share.ShareAnswer
import io.github.theprismsystem.savehalla.core.share.ShareChoice
import io.github.theprismsystem.savehalla.core.share.ShareQuestion
import io.github.theprismsystem.savehalla.core.share.ShareRecords
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Conflict
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.core.sync.SyncResult
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AttentionTest {
    private val ran = SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList())

    @Test
    fun aProblemIsToldOnce() {
        val file = File.createTempFile("records", ".json").also { it.delete() }
        val records = JsonFileStore(file, SyncRecords.serializer()) { SyncRecords() }
        assertEquals(AttentionKind.SYNC_FAILED, records.noteError(PKG, EmulatorError("disk full", 1)))
        assertNull(records.noteError(PKG, EmulatorError("disk full", 2)))
        val note = EmulatorError("Choose the folder", 3, ran = true)
        assertEquals(AttentionKind.EMULATOR_NOTE, records.noteError(PKG, note))
        assertEquals(note, records.read().emulatorErrors[PKG])
        file.delete()
    }

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
        const val SHOWN = 1_000L
    }

    private fun failing(vararg errors: Pair<String, String>) =
        SyncRecords(
            errors.associate { (path, error) ->
                GameKey(PKG, path) to GameRecord(1, pkg = PKG, errors = GameErrors(pull = error))
            },
        )

    @Test
    fun aRunWithNothingNewAsksNothing() {
        assertEquals(emptyList(), ran.attention(SyncRecords(), SyncRecords(), null))
        val known = failing("/games/a.iso" to "disk full")
        assertEquals(emptyList(), ran.attention(known, known, null))
    }

    @Test
    fun aRunAsksForTheFirstOfEachKind() {
        val conflict = Conflict("/games/c.iso", 1, PKG)
        val before = failing("/games/a.iso" to "disk full")
        val after =
            failing("/games/a.iso" to "disk full", "/games/b.iso" to "too large")
                .copy(conflicts = mapOf(conflict.key to conflict))
        assertEquals(
            listOf(
                Attention(AttentionKind.WHICH_GAME, "w.iso", about = "/games/w.iso"),
                Attention(AttentionKind.UPLOAD_FAILED, "b.iso", "too large", "/games/b.iso"),
                Attention(AttentionKind.CONFLICT, "c.iso", about = "/games/c.iso"),
                Attention(AttentionKind.NEWER_IN_ROMM, "d.iso", about = "/games/d.iso"),
            ),
            ran.copy(deferred = listOf("/games/d.iso", "/games/e.iso")).attention(before, after, "/games/w.iso"),
        )
        assertEquals(emptyList(), ran.attention(after, after, null))
    }

    @Test
    fun aGameThatFailsForAnotherReasonIsNamedAgain() {
        val told = ran.attention(failing("/games/a.iso" to "disk full"), failing("/games/a.iso" to "too large"), null)
        assertEquals(listOf(Attention(AttentionKind.UPLOAD_FAILED, "a.iso", "too large", "/games/a.iso")), told)
    }

    @Test
    fun pullsThatDidNotComeDownAreNamed() {
        val offer = LaunchOffer(gshe, RommSave(70, "save.zip", "autosave", "now", "hash", 1, "dolphin", null), false)
        assertEquals(emptyList(), listOf(offer to PullOutcome.Pulled).attention { "Disc" })
        assertEquals(
            listOf(
                Attention(AttentionKind.SIGNED_OUT, null),
                Attention(AttentionKind.CONFLICT, "Disc", about = gshe.game.path),
            ),
            listOf(offer to PullOutcome.SignedOut, offer to PullOutcome.Conflict).attention { "Disc" },
        )
    }

    private val game = "/games/a.iso"
    private val watching =
        Settings(serverUrl = "https://romm.example", deviceId = "dev-1", backupStarted = true, watched = setOf(PKG))

    private fun settled(
        kind: AttentionKind,
        about: String? = game,
        settings: Settings = watching,
        records: SyncRecords = SyncRecords(),
        pending: PendingAnswers = PendingAnswers(),
    ) = Unsettled(settings, records, pending, helperRunning = false).isSettled(kind, about, SHOWN)

    @Test
    fun aQuestionIsSettledOnceAnswered() {
        assertFalse(settled(AttentionKind.WHICH_GAME, pending = PendingAnswers(mapOf(PKG to listOf(game)))))
        assertTrue(settled(AttentionKind.WHICH_GAME, pending = PendingAnswers(mapOf(PKG to listOf("/games/b.iso")))))
        // One from an older version doesn't say what it's about.
        assertFalse(settled(AttentionKind.WHICH_GAME, about = null))
    }

    @Test
    fun aFailedGameIsSettledOnceItSyncs() {
        val failed = failing(game to "disk full")
        assertFalse(settled(AttentionKind.UPLOAD_FAILED, records = failed))
        assertTrue(settled(AttentionKind.UPLOAD_FAILED, records = failing("/games/b.iso" to "disk full")))
        val synced = SyncRecords(mapOf(GameKey(PKG, game) to GameRecord(1, pkg = PKG)))
        assertTrue(settled(AttentionKind.UPLOAD_FAILED, records = synced))
        assertTrue(settled(AttentionKind.UPLOAD_FAILED, records = failed, settings = watching.copy(watched = setOf())))
    }

    @Test
    fun aConflictIsSettledOnceChosen() {
        val conflict = Conflict(game, 1, PKG)
        val open = SyncRecords(conflicts = mapOf(conflict.key to conflict))
        assertFalse(settled(AttentionKind.CONFLICT, records = open))
        assertTrue(settled(AttentionKind.CONFLICT, "/games/b.iso", records = open))
        assertTrue(settled(AttentionKind.CONFLICT))
        assertTrue(settled(AttentionKind.CONFLICT, records = open, settings = watching.copy(watched = emptySet())))
    }

    @Test
    fun aNewerSaveIsSettledOnceTheGameSyncs() {
        fun synced(
            up: Long?,
            down: Long?,
        ) = SyncRecords(mapOf(GameKey(PKG, game) to GameRecord(1, pkg = PKG, uploadedAtMs = up, pulledAtMs = down)))
        assertFalse(settled(AttentionKind.NEWER_IN_ROMM))
        assertFalse(settled(AttentionKind.NEWER_IN_ROMM, records = synced(null, null)))
        assertFalse(settled(AttentionKind.NEWER_IN_ROMM, records = synced(SHOWN - 1, null)))
        assertTrue(settled(AttentionKind.NEWER_IN_ROMM, records = synced(SHOWN - 1, SHOWN + 1)))
        val conflict = Conflict(game, 1, PKG)
        val asked = synced(SHOWN + 1, null).copy(conflicts = mapOf(conflict.key to conflict))
        assertFalse(settled(AttentionKind.NEWER_IN_ROMM, records = asked))
    }

    @Test
    fun anEmulatorsProblemIsSettledOnceItSyncs() {
        val failed = SyncRecords(emulatorErrors = mapOf(PKG to EmulatorError("disk full", 1)))
        assertFalse(settled(AttentionKind.SYNC_FAILED, PKG, records = failed))
        assertTrue(settled(AttentionKind.SYNC_FAILED, PKG))
        val off = watching.copy(watched = emptySet())
        assertTrue(settled(AttentionKind.SYNC_FAILED, PKG, off, failed))
        val noted = SyncRecords(emulatorErrors = mapOf(PKG to EmulatorError("Choose the folder", 1, ran = true)))
        assertTrue(settled(AttentionKind.SYNC_FAILED, PKG, records = noted))
        assertFalse(settled(AttentionKind.EMULATOR_NOTE, PKG, records = noted))
        assertTrue(settled(AttentionKind.EMULATOR_NOTE, PKG, records = failed))
        assertTrue(settled(AttentionKind.EMULATOR_NOTE, PKG, off, noted))
        assertTrue(settled(AttentionKind.EMULATOR_NOTE, PKG))
        val asks = SyncRecords(profileChoices = mapOf(PKG to listOf("a", "b")))
        assertFalse(settled(AttentionKind.NEEDS_PROFILE, PKG, records = asks))
        assertTrue(settled(AttentionKind.NEEDS_PROFILE, PKG, off, asks))
        assertTrue(settled(AttentionKind.NEEDS_PROFILE, PKG, watching.copy(profiles = mapOf(PKG to "a")), asks))
        assertTrue(settled(AttentionKind.NEEDS_PROFILE, PKG))
    }

    @Test
    fun theHelperAndTheSignInAreSettledOnceTheyWork() {
        assertTrue(settled(AttentionKind.SIGNED_OUT, null))
        assertFalse(settled(AttentionKind.SIGNED_OUT, null, Settings()))
        val running = Unsettled(watching, SyncRecords(), PendingAnswers(), helperRunning = true)
        val helper =
            listOf(AttentionKind.HELPER_STOPPED, AttentionKind.HELPER_START_SCRIPT, AttentionKind.HELPER_NAME_TAKEN)
        assertTrue(helper.none { settled(it, null) })
        assertTrue(helper.all { running.isSettled(it, null, SHOWN) })
        // These tell of something that happened, which nothing undoes.
        assertFalse(running.isSettled(AttentionKind.STORE_RESET, "records.json", SHOWN))
        assertFalse(running.isSettled(AttentionKind.HELPER_REFUSED, null, SHOWN))
    }

    @Test
    fun aQuestionAboutDifferentSavesIsSettledOnceAnswered() {
        val shares =
            ShareRecords(
                questions = mapOf(game to ShareQuestion(mapOf(PKG to ShareChoice("1", 1), "b" to ShareChoice("2", 2)))),
            )
        val both = watching.copy(watched = setOf(PKG, "b"), sameSaves = SameSaves(all = true))
        val now = { all: ShareRecords ->
            Unsettled(
                both,
                SyncRecords(),
                PendingAnswers(),
                false,
                all,
            ).isSettled(AttentionKind.WHICH_SAVES, game, SHOWN)
        }
        assertFalse(now(shares))
        assertTrue(now(shares.copy(answers = mapOf(game to ShareAnswer(PKG, "1")))))
        assertEquals(1, StatusModel.needsAnswer(PendingAnswers(), SyncRecords(), both, shares))
    }
}
