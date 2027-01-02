package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.StartText
import io.github.theprismsystem.savehalla.start.noticeText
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
        assertNull(running.problemAfter(LaunchResult.Denied, byPlayer = false))
        assertFalse(running.offersStartFile())
        assertFalse(running.provesStartFile(LaunchResult.NeedsPlayer(PATH)))
        val fromFile = running.copy(hello = hello.copy(starter = StartFile.STARTER))
        assertTrue(fromFile.provesStartFile(LaunchResult.NeedsPlayer(PATH)))
        // The boot script can start one while the player uses su.
        assertFalse(fromFile.provesStartFile(null))
        assertFalse(LaunchResult.Denied.provesStartFile(LaunchResult.NeedsPlayer(PATH)))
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

    private val problems =
        listOf(
            LaunchResult.NoRoot,
            LaunchResult.Denied,
            LaunchResult.Failed("thor", "binder died"),
            LaunchResult.NoReply("su"),
            LaunchResult.NameTaken("org.squatter"),
            LaunchResult.NeedsPlayer(PATH),
            LaunchResult.NeedsTap,
        )

    @Test
    fun onlyARefusalAndAWaitingStartFileLeaveTheNextTryToThePlayer() {
        // The root service can come back by itself, and su once the player allows SaveHalla again.
        assertEquals(
            listOf(LaunchResult.Denied, LaunchResult.NeedsPlayer(PATH)),
            problems.filter { it.waitsForPlayer() },
        )
    }

    @Test
    fun whereRootFailsTheStartFileIsOffered() {
        assertEquals(problems.take(4), problems.filter { it.offersStartFile() })
    }

    @Test
    fun aProblemIsToldOnceUnlessThePlayerAsked() {
        val failed = LaunchResult.NoReply("su")
        assertTrue(failed.isNews(null, byPlayer = false))
        assertFalse(failed.isNews(failed, byPlayer = false))
        assertTrue(failed.isNews(failed, byPlayer = true))
        assertTrue(failed.isNews(LaunchResult.Denied, byPlayer = false))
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
            LaunchResult.NeedsTap to (AttentionKind.HELPER_START_SCRIPT to StartText(R.string.helper_needs_tap_here)),
        ).forEach { (launched, told) -> assertEquals(told, launched.notice() to launched.text()) }
        // The notification shows outside the app, so it also says where the button is.
        assertEquals(StartText(R.string.helper_needs_tap), LaunchResult.NeedsTap.noticeText())
        assertEquals(LaunchResult.Denied.text(), LaunchResult.Denied.noticeText())
    }

    @Test
    fun aStartNobodyAskedForLeavesTheStepsOfAWaitingStartFile() {
        val waiting = LaunchResult.NeedsPlayer(PATH)
        listOf(LaunchResult.NeedsTap, LaunchResult.NoReply("su"), LaunchResult.Denied).forEach {
            assertEquals(waiting, it.problemAfter(waiting, byPlayer = false))
            assertEquals(it, it.problemAfter(waiting, byPlayer = true))
            assertEquals(it, it.problemAfter(null, byPlayer = false))
        }
        assertEquals(waiting, waiting.problemAfter(LaunchResult.NeedsTap, byPlayer = true))
    }

    private companion object {
        const val PATH = "Download/SaveHalla/start-savehalla.sh"
    }
}
