package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.service.AttentionKind
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LaunchNoticeTest {
    @Test
    fun aRunningHelperNeedsNoNotice() {
        val session =
            HelperSession(ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream(), CoroutineScope(Dispatchers.IO))
        val hello = HelloOk(1, HelperProtocol.VERSION, 1, "su", 0)
        assertNull(LaunchResult.Running(session, hello).notice())
        session.close()
    }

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
