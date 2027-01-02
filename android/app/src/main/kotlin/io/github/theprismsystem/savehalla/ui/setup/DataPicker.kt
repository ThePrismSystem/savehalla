package io.github.theprismsystem.savehalla.ui.setup

import android.os.Environment
import io.github.theprismsystem.savehalla.core.data.DataTrouble
import io.github.theprismsystem.savehalla.core.data.FoundData
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.restoreData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** The choice of a folder for SaveHalla's data, as the setup and Settings show it. */
data class DataUi(
    val filesAccess: Boolean = false,
    /** The folder in use, or null while the data is private. */
    val folder: String? = null,
    /** What is wrong with [folder] now. */
    val trouble: DataTrouble? = null,
    /** The files that couldn't be read when the data was restored. */
    val unreadable: List<String> = emptyList(),
    /** The data of an earlier install in the folder just picked. The setup asks what to do with it. */
    val found: FoundData? = null,
    val working: Boolean = false,
    /** The folder just picked can't be used. */
    val error: Boolean = false,
)

data class DataActions(
    val onKeepPrivate: () -> Unit = {},
    val onChoose: () -> Unit = {},
    val onAllowFiles: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onStartFresh: () -> Unit = {},
    val onPickAnother: () -> Unit = {},
)

/** Moves SaveHalla's data where the player wants it. With [offersRestore], it asks about data already there. */
class DataPicker(
    private val graph: SyncGraph,
    private val scope: CoroutineScope,
    private val offersRestore: Boolean,
    private val onDone: () -> Unit,
) {
    private val current = MutableStateFlow(DataUi())
    val state: StateFlow<DataUi> = current

    fun refresh() {
        scope.launch(Dispatchers.IO) { look() }
    }

    private fun look() {
        val folder = graph.data.current?.path
        val trouble = DataTrouble.of(graph.data)
        val unreadable = graph.data.unreadable
        val access = Environment.isExternalStorageManager()
        current.update {
            it.copy(filesAccess = access, folder = folder, trouble = trouble, unreadable = unreadable)
        }
    }

    fun keepPrivate() = work { graph.data.use(null) }

    /** Uses the folder a document tree link points to. */
    fun pick(link: String) {
        val folder = DocumentTree.toPath(link)?.let(::File)
        if (folder == null) {
            current.update { it.copy(error = true) }
            return
        }
        scope.launch(Dispatchers.IO) {
            val found = if (offersRestore) graph.data.find(folder) else null
            if (found ==
                null
            ) {
                work { graph.data.use(folder) }
            } else {
                current.update { it.copy(found = found, error = false) }
            }
        }
    }

    /** Takes the settings from the data that was found, and goes on keeping it there. */
    fun restore() = withFound(graph::restoreData)

    fun startFresh() = withFound { graph.data.use(it) }

    fun pickAnother() = current.update { it.copy(found = null) }

    /** Keeps the save backups for good, or for 30 days. */
    fun keepBackups(forGood: Boolean) = work { graph.settings.update { it.copy(keepBackups = forGood) } }

    private fun withFound(use: (File) -> Unit) {
        current.value.found?.let { found -> work { use(found.folder) } }
    }

    private fun work(change: () -> Unit) {
        current.update { it.copy(working = true, error = false) }
        // In the app's own scope: leaving the screen must not stop a move between two files.
        graph.scope.launch {
            val done =
                try {
                    change()
                    true
                } catch (_: IOException) {
                    false
                }
            look()
            current.update { it.copy(working = false, found = if (done) null else it.found, error = !done) }
            if (done) onDone()
        }
    }
}
