package io.github.theprismsystem.savehalla.work

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.store.isFullStorage
import io.github.theprismsystem.savehalla.core.sync.forLog
import kotlinx.coroutines.CoroutineExceptionHandler
import java.io.IOException

/**
 * What becomes of the player's taps whose work can't read or write a file, as on a full storage: the player hears
 * of it, and the app goes on. Anything else is a bug, and ends the app as it would without this.
 */
@DeviceOnly
internal fun failedWork(context: Context) =
    CoroutineExceptionHandler { _, e ->
        if (e !is IOException) throw e
        Log.e(TAG, "Work stopped: ${e.forLog()}")
        context.tell(if (e.isFullStorage) R.string.err_storage_full else R.string.err_not_done)
    }

/** Shows [message] over whatever screen is open, for what no screen has a place for. */
@DeviceOnly
internal fun Context.tell(
    @StringRes message: Int,
) {
    Handler(Looper.getMainLooper()).post { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }
}

private const val TAG = "SaveHalla"
