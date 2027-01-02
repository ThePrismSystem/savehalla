package io.github.theprismsystem.savehalla.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.plus

/** A screen's view model over the app's stores. */
abstract class GraphViewModel(
    app: Application,
) : AndroidViewModel(app) {
    protected val graph = SyncGraph.get(app)

    /** For the work of this screen. The player hears of a tap whose work failed, as on a full storage. */
    protected val screenScope: CoroutineScope = viewModelScope + graph.failures
}
