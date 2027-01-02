package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.StartText
import io.github.theprismsystem.savehalla.start.text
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
    fun aRunningHelperIsNoProblem() {
        val session =
            HelperSession(ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream(), CoroutineScope(Dispatchers.IO))
        val hello = HelloOk(1, HelperProtocol.VERSION, 1, "su", 0)
        val running = LaunchResult.Running(session, hello)
        assertNull(running.problemAfter(LaunchResult.Denied))
        assertNull(running.text())
        assertFalse(running.waitsForPlayer())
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
        assertFalse(LaunchResult.NeedsTap.worthRetrying())
    }

    @Test
    fun whatOnlyThePlayerCanChangeIsNotAskedForAgain() {
        listOf(LaunchResult.NoRoot, LaunchResult.Denied, LaunchResult.NeedsPlayer(PATH), LaunchResult.NeedsTap)
            .forEach { assertTrue(it.waitsForPlayer(), "$it") }
        assertFalse(LaunchResult.NameTaken("org.squatter").waitsForPlayer())
        assertFalse(LaunchResult.NoReply("su").waitsForPlayer())
        assertFalse(LaunchResult.Failed("thor", "binder died").waitsForPlayer())
    }

    @Test
    fun everyStartThatDoesntRunTheHelperSaysWhy() {
        mapOf(
            LaunchResult.NoRoot to (AttentionKind.HELPER_STOPPED to StartText(R.string.helper_no_root)),
            LaunchResult.Denied to (AttentionKind.HELPER_STOPPED to StartText(R.string.helper_denied)),
            LaunchResult.Failed("thor", "binder died") to
                (AttentionKind.HELPER_STOPPED to StartText(R.string.helper_failed, "binder died")),
            LaunchResult.NoReply("su") to (AttentionKind.HELPER_STOPPED to StartText(R.string.helper_no_reply)),
            LaunchResult.NameTaken("org.squatter") to
                (AttentionKind.HELPER_NAME_TAKEN to StartText(R.string.helper_name_taken, "org.squatter")),
            LaunchResult.NeedsPlayer(PATH) to
                (AttentionKind.HELPER_START_SCRIPT to StartText(R.string.setup_script_steps, PATH)),
            LaunchResult.NeedsTap to (AttentionKind.HELPER_START_SCRIPT to StartText(R.string.helper_needs_tap)),
        ).forEach { (launched, told) -> assertEquals(told, launched.notice() to launched.text()) }
    }

    @Test
    fun aStartNobodyAskedForLeavesTheStepsOfAWaitingStartFile() {
        val waiting = LaunchResult.NeedsPlayer(PATH)
        assertEquals(waiting, LaunchResult.NeedsTap.problemAfter(waiting))
        assertEquals(LaunchResult.NeedsTap, LaunchResult.NeedsTap.problemAfter(null))
        assertEquals(LaunchResult.NeedsTap, LaunchResult.NeedsTap.problemAfter(LaunchResult.Denied))
        assertEquals(LaunchResult.Denied, LaunchResult.Denied.problemAfter(waiting))
        assertEquals(waiting, waiting.problemAfter(LaunchResult.NeedsTap))
    }

    private companion object {
        const val PATH = "Download/SaveHalla/start-savehalla.sh"
    }
}
