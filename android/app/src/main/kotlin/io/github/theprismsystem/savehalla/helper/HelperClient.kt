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
    /** Who listens at the helper's name without being root, as the last [connect] found. */
    @Volatile
    private var squatter: Int? = null

    /** The app that took the helper's name, or its user ID, or null when none has. */
    fun inTheWay(): String? = squatter?.let { context.packageManager.getNameForUid(it) ?: "UID $it" }

    /** A session with the helper, or null when none is listening or the one listening isn't root. */
    suspend fun connect(scope: CoroutineScope): HelperSession? =
        withContext(Dispatchers.IO) {
            val socket = LocalSocket()
            try {
                val name = HelperNames.socket(context.packageName)
                socket.connect(LocalSocketAddress(name, LocalSocketAddress.Namespace.ABSTRACT))
                val uid = socket.peerCredentials.uid
                squatter = uid.takeIf { it != 0 }
                if (uid == 0) {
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
                squatter = null
                socket.close()
                null
            }
        }
}
