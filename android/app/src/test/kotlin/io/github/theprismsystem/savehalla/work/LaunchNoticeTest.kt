package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    fun startsThatMayWorkNextTimeAreRetried() {
        // The close that started the sync waits for the retry instead of the six-hour check.
        assertTrue(LaunchResult.NoReply("su").worthRetrying())
        assertTrue(LaunchResult.Failed("thor", "binder died").worthRetrying())
        assertFalse(LaunchResult.NoRoot.worthRetrying())
        assertFalse(LaunchResult.Denied.worthRetrying())
        assertFalse(LaunchResult.NeedsPlayer("/sdcard/start.sh").worthRetrying())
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

    @Test
    fun anAppInTheHelpersPlaceIsNamed() {
        val taken = LaunchResult.NameTaken("org.squatter")
        assertEquals(AttentionKind.HELPER_NAME_TAKEN to "org.squatter", taken.notice())
        assertFalse(taken.worthRetrying())
    }
}
