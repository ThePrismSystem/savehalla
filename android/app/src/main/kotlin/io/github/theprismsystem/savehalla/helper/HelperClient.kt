package io.github.theprismsystem.savehalla.helper

import android.content.Context
import android.net.LocalSocket
import android.net.LocalSocketAddress
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** The app's way in to the root helper. */
@DeviceOnly
class HelperClient(
    private val context: Context,
) {
    /** A session with the helper, or null when none is listening or the one listening isn't root. */
    suspend fun connect(scope: CoroutineScope): HelperSession? =
        withContext(Dispatchers.IO) {
            val socket = LocalSocket()
            try {
                val name = HelperNames.socket(context.packageName)
                socket.connect(LocalSocketAddress(name, LocalSocketAddress.Namespace.ABSTRACT))
                if (socket.peerCredentials.uid == 0) {
                    HelperSession(socket.inputStream, socket.outputStream, scope) {
                        // Closing the streams alone leaves the reader blocked and the helper waiting.
                        runCatching { socket.shutdownInput() }
                        runCatching { socket.shutdownOutput() }
                        socket.close()
                    }
                } else {
                    socket.close()
                    null
                }
            } catch (_: IOException) {
                socket.close()
                null
            }
        }
}
