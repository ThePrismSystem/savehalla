package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.service.AttentionKind
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlin.test.Test
import kotlin.test.assertEquals

class LaunchNoticeTest {
    @Test
    fun everyStartThatDoesntRunTheHelperSaysSo() {
        assertEquals(AttentionKind.HELPER_STOPPED to null, LaunchResult.Denied.notice())
        assertEquals(AttentionKind.HELPER_STOPPED to null, LaunchResult.NoRoot.notice())
        assertEquals(AttentionKind.HELPER_STOPPED to null, LaunchResult.Failed("thor", "binder died").notice())
        assertEquals(AttentionKind.HELPER_STOPPED to null, LaunchResult.NoReply("su").notice())
        assertEquals(
            AttentionKind.HELPER_START_SCRIPT to "/sdcard/start.sh",
            LaunchResult.NeedsPlayer("/sdcard/start.sh").notice(),
        )
    }
}
