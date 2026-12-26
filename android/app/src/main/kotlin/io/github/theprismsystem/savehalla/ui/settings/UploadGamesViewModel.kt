package io.github.theprismsystem.savehalla.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.signin.SignInScopes
import io.github.theprismsystem.savehalla.ui.setup.SetupSignIn
import io.github.theprismsystem.savehalla.ui.setup.SignInUi
import io.github.theprismsystem.savehalla.ui.setup.androidId
import io.github.theprismsystem.savehalla.ui.setup.deviceName
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.UploadGamesWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [signIn] is the sign-in that asks RomM to allow uploads, while it's open. [refused] says RomM didn't. */
data class UploadGamesUi(
    val on: Boolean = false,
    val signIn: SignInUi? = null,
    val refused: Boolean = false,
)

/**
 * "Upload games RomM doesn't have". Turning it on needs RomM to allow uploads. Without that, the
 * player signs in again and is asked for the wider permission. The setting turns on once RomM
 * grants it.
 */
class UploadGamesViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val changes = MutableStateFlow(0)
    private val asking = MutableStateFlow(false)
    private val refused = MutableStateFlow(false)
    val signIn =
        SetupSignIn(graph, viewModelScope, deviceName(app), androidId(app), { SignInScopes.of(uploadGames = true) }) {
            signedIn()
        }

    val state: StateFlow<UploadGamesUi> =
        combine(changes, asking, refused, signIn.state) { _, open, no, ui ->
            UploadGamesUi(graph.settings.read().uploadGames, ui.takeIf { open }, no)
        }.flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.Eagerly, UploadGamesUi())

    fun turn(on: Boolean) {
        refused.value = false
        viewModelScope.launch(Dispatchers.IO) {
            val settings = graph.settings.read()
            when {
                !on -> set(false)
                SignInScopes.allowUploads(settings.scopes) -> set(true)
                else -> {
                    signIn.prefill(settings.serverUrl)
                    asking.value = true
                    signIn.check()
                }
            }
        }
    }

    /** Closes the sign-in. The setting stays off. */
    fun close() {
        signIn.cancel()
        asking.value = false
    }

    private fun signedIn() {
        asking.value = false
        val allowed = SignInScopes.allowUploads(graph.settings.read().scopes)
        refused.value = !allowed
        set(allowed)
    }

    private fun set(on: Boolean) {
        graph.settings.update { it.copy(uploadGames = on) }
        val app = getApplication<Application>()
        if (on) UploadGamesWorker.schedule(app) else UploadGamesWorker.cancel(app)
        changes.update { it + 1 }
    }
}
