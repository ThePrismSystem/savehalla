package io.github.theprismsystem.savehalla.helper

import android.net.LocalSocket
import android.net.LocalSocketAddress
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import kotlin.system.exitProcess

/**
 * For the device test: connects as whoever runs it and exits 0 when the helper answers,
 * 3 when it refuses, and 2 when nothing listens.
 */
@DeviceOnly
object HelperProbe {
    private const val SERVED = 0
    private const val NOTHING = 2
    private const val REFUSED = 3
    private const val TIMEOUT_MS = 5_000L

    @JvmStatic
    fun main(args: Array<String>) {
        val socket = LocalSocket()
        try {
            socket.connect(
                LocalSocketAddress(
                    HelperNames.socket(BuildConfig.APPLICATION_ID),
                    LocalSocketAddress.Namespace.ABSTRACT,
                ),
            )
        } catch (_: IOException) {
            println("probe found no helper ($NOTHING)")
            exitProcess(NOTHING)
        }
        val session = HelperSession(socket.inputStream, socket.outputStream, CoroutineScope(Dispatchers.IO))
        val served =
            runCatching {
                runBlocking {
                    withTimeout(TIMEOUT_MS) { session.call { Hello(it, HelperProtocol.VERSION, 0, emptyList()) } }
                }
            }.getOrNull()?.first is HelloOk
        session.close()
        if (served) {
            println("probe served ($SERVED)")
            exitProcess(SERVED)
        }
        println("probe refused ($REFUSED)")
        exitProcess(REFUSED)
    }
}
