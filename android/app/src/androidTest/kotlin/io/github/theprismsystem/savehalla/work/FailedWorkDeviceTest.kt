package io.github.theprismsystem.savehalla.work

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class FailedWorkDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val graph = SyncGraph.get(context)

    /** Without the handler the exception would end the app, and this test run with it. */
    @Test
    fun aFullStorageDoesNotEndTheApp() =
        runBlocking {
            val failed = graph.scope.launch { throw IOException("write failed: ENOSPC (No space left on device)") }
            failed.join()
            assertTrue(failed.isCancelled)
            graph.scope.launch {}.join()
        }

    @Test
    fun aBugIsNotHidden() {
        assertFailsWith<IllegalStateException> {
            failedWork(context).handleException(EmptyCoroutineContext, IllegalStateException())
        }
    }
}
