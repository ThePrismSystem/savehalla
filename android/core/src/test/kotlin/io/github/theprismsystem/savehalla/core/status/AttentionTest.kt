package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.launch.LaunchOffer
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.sync.Conflict
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.core.sync.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals

class AttentionTest {
    private val ran = SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList())

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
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
                Attention(AttentionKind.WHICH_GAME, "w.iso"),
                Attention(AttentionKind.UPLOAD_FAILED, "b.iso", "too large"),
                Attention(AttentionKind.CONFLICT, "c.iso"),
                Attention(AttentionKind.NEWER_IN_ROMM, "d.iso"),
            ),
            ran.copy(deferred = listOf("/games/d.iso", "/games/e.iso")).attention(before, after, "/games/w.iso"),
        )
        assertEquals(emptyList(), ran.attention(after, after, null))
    }

    @Test
    fun aGameThatFailsForAnotherReasonIsNamedAgain() {
        val told = ran.attention(failing("/games/a.iso" to "disk full"), failing("/games/a.iso" to "too large"), null)
        assertEquals(listOf(Attention(AttentionKind.UPLOAD_FAILED, "a.iso", "too large")), told)
    }

    @Test
    fun pullsThatDidNotComeDownAreNamed() {
        val offer = LaunchOffer(gshe, RommSave(70, "save.zip", "autosave", "now", "hash", 1, "dolphin", null), false)
        assertEquals(emptyList(), listOf(offer to PullOutcome.Pulled).attention { "Disc" })
        assertEquals(
            listOf(Attention(AttentionKind.SIGNED_OUT, null), Attention(AttentionKind.CONFLICT, "Disc")),
            listOf(offer to PullOutcome.SignedOut, offer to PullOutcome.Conflict).attention { "Disc" },
        )
    }
}
