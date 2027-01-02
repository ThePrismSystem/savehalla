package io.github.theprismsystem.savehalla.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.store.againAfter
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.plus

/** A screen's view model over the app's stores. */
abstract class GraphViewModel(
    app: Application,
) : AndroidViewModel(app) {
    protected val graph = SyncGraph.get(app)

    /** For the work of this screen. The player hears of a tap whose work failed, as on a full storage. */
    protected val screenScope: CoroutineScope = viewModelScope + graph.failures

    /** This flow, which goes on once a file can be read or written again. A screen's state would stop for good. */
    protected fun <T> Flow<T>.lasting(): Flow<T> =
        againAfter(AGAIN_MS) { Log.e(TAG, "A screen waits for a file: ${it.forLog()}") }

    private companion object {
        const val TAG = "SaveHalla"
        const val AGAIN_MS = 5_000L
    }
}
