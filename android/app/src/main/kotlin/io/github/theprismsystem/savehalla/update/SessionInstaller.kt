package io.github.theprismsystem.savehalla.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.os.Build
import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.update.InstallResult
import io.github.theprismsystem.savehalla.core.update.UpdateInstaller
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Installs an APK with Android's own installer. Android ends the app when it replaces it, so an update that
 * works mostly gives no answer.
 */
@DeviceOnly
class SessionInstaller(
    private val context: Context,
) : UpdateInstaller {
    private val installer = context.packageManager.packageInstaller

    /** The last session handed to Android. Android drops it once the install is over or given up. */
    @Volatile
    private var last: Int? = null

    override fun isInstalling(): Boolean = last?.let(installer::getSessionInfo) != null

    override suspend fun install(
        apk: File,
        mayAsk: Boolean,
    ): InstallResult =
        try {
            val id = installer.createSession(params(apk))
            last = id
            try {
                installer.openSession(id).use { session ->
                    write(apk, session)
                    answer(session, id, mayAsk)
                }
            } catch (e: IOException) {
                abandon(id)
                throw e
            }
        } catch (e: IOException) {
            Log.w(TAG, "Android took no update", e)
            InstallResult.FAILED
        } catch (e: SecurityException) {
            Log.w(TAG, "Android refused the update", e)
            InstallResult.FAILED
        }

    /** Android refuses this for a session that it already finished. */
    private fun abandon(id: Int) {
        try {
            installer.abandonSession(id)
        } catch (e: SecurityException) {
            Log.w(TAG, "The update's session is gone", e)
        }
    }

    private fun write(
        apk: File,
        session: PackageInstaller.Session,
    ) = session.openWrite(apk.name, 0, apk.length()).use { out ->
        apk.inputStream().use { it.copyTo(out) }
        session.fsync(out)
    }

    private fun params(apk: File) =
        SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }

    private suspend fun answer(
        session: PackageInstaller.Session,
        id: Int,
        mayAsk: Boolean,
    ): InstallResult =
        suspendCancellableCoroutine { waiting ->
            val action = "${context.packageName}.UPDATE_$id"
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        from: Context,
                        intent: Intent,
                    ) {
                        val result = resultOf(intent, id, mayAsk) ?: return
                        context.unregisterReceiver(this)
                        if (waiting.isActive) waiting.resume(result)
                    }
                }
            // Android's answer comes as this app's own broadcast, by the pending intent below.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, IntentFilter(action), context.packageName + OWN, null)
            }
            waiting.invokeOnCancellation {
                context.unregisterReceiver(receiver)
                abandon(id)
            }
            session.commit(statusSender(action, id))
        }

    private fun statusSender(
        action: String,
        id: Int,
    ) = PendingIntent
        .getBroadcast(
            context,
            id,
            Intent(action).setPackage(context.packageName),
            // Android adds its answer to the intent, so it has to be mutable.
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
        ).intentSender

    /** Null while Android still asks the player. */
    private fun resultOf(
        intent: Intent,
        id: Int,
        mayAsk: Boolean,
    ): InstallResult? =
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> InstallResult.INSTALLED
            PackageInstaller.STATUS_FAILURE_ABORTED -> InstallResult.CANCELLED
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val question = if (mayAsk) questionIn(intent) else null
                if (question != null) {
                    context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    null
                } else {
                    abandon(id)
                    InstallResult.NEEDS_PLAYER
                }
            }
            else -> {
                val why = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Log.w(TAG, "Android didn't install the update: $status $why")
                InstallResult.FAILED
            }
        }

    private fun questionIn(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }

    private companion object {
        const val TAG = "update"

        /** The permission androidx.core declares for an app's own broadcasts. */
        const val OWN = ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
    }
}
