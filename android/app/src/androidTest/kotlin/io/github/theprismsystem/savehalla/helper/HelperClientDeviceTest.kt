package io.github.theprismsystem.savehalla.helper

import android.content.Context
import android.content.ContextWrapper
import android.net.LocalServerSocket
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The app talks only to a helper that is root, whoever listens at the helper's name. */
@RunWith(AndroidJUnit4::class)
class HelperClientDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun close() = scope.cancel()

    @Test
    fun aListenerThatIsNotRootIsRefused() =
        runBlocking {
            val client = HelperClient(named("$NAME.taken"))
            LocalServerSocket(HelperNames.socket("$NAME.taken")).use {
                assertNull(client.connect(scope))
                assertEquals(context.packageName, client.inTheWay())
            }
            // Nobody has the name any more.
            assertNull(client.connect(scope))
            assertNull(client.inTheWay())
        }

    @Test
    fun theRootHelperIsAccepted() =
        runBlocking {
            val client = HelperClient(context)
            assertNotNull(client.connect(scope), "No helper; run scripts/device-test.sh").close()
            assertNull(client.inTheWay())
        }

    /** [context] with the package name [name], so its helper has a socket name of its own. */
    private fun named(name: String): Context =
        object : ContextWrapper(context) {
            override fun getPackageName(): String = name
        }

    private companion object {
        const val NAME = "io.github.theprismsystem.savehalla.test"
    }
}
