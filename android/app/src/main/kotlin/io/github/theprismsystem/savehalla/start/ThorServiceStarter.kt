package io.github.theprismsystem.savehalla.start

import android.annotation.SuppressLint
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import io.github.theprismsystem.savehalla.DeviceOnly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Starts the helper through the root service AYN ships on the Thor ("Run a script as root"),
 * which needs no root manager. Transaction 0 takes the command and "0" (don't wait for output),
 * with no interface token.
 */
@DeviceOnly
class ThorServiceStarter : Starter {
    override val id = "thor"

    override suspend fun available(): Boolean = withContext(Dispatchers.IO) { service() != null }

    override suspend fun start(command: String): StartResult =
        withContext(Dispatchers.IO) {
            val binder = service() ?: return@withContext StartResult.Failed("The Thor root service isn't running")
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeStringArray(arrayOf(command, NO_WAIT))
                runCatching { binder.transact(TRANSACTION, data, reply, 0) }
                    .map { StartResult.Sent }
                    .getOrElse { e ->
                        // transact passes on what the service throws, such as a SecurityException from a caller check.
                        if (e !is RemoteException && e !is RuntimeException) throw e
                        StartResult.Failed(e.message ?: "The Thor root service didn't answer")
                    }
            } finally {
                data.recycle()
                reply.recycle()
            }
        }

    // ServiceManager is hidden, but reading a service by name is allowed for apps.
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun service(): IBinder? =
        runCatching {
            Class
                .forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, SERVICE) as IBinder?
        }.getOrNull()

    private companion object {
        const val SERVICE = "PServerBinder"
        const val TRANSACTION = 0
        const val NO_WAIT = "0"
    }
}
