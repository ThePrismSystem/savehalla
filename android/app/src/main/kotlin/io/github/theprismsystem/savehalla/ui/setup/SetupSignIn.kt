package io.github.theprismsystem.savehalla.ui.setup

import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.runCancellable
import io.github.theprismsystem.savehalla.core.signin.ApprovalLink
import io.github.theprismsystem.savehalla.core.signin.DeviceSignIn
import io.github.theprismsystem.savehalla.core.signin.InstallId
import io.github.theprismsystem.savehalla.core.signin.ServerAddress
import io.github.theprismsystem.savehalla.core.signin.ServerCheck
import io.github.theprismsystem.savehalla.core.signin.ServerCheckResult
import io.github.theprismsystem.savehalla.core.signin.SignInResult
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The sign-in step: checks the address, then runs RomM's device sign-in and keeps the token. */
class SetupSignIn(
    private val graph: SyncGraph,
    private val scope: CoroutineScope,
    private val deviceName: String,
    /** Android's ID for this app on this device, which stays the same after a reinstall. */
    private val androidId: String?,
    /** What to ask RomM to allow. */
    private val scopes: suspend () -> List<String>,
    private val onSignedIn: () -> Unit,
) {
    private val current = MutableStateFlow<SignInUi>(SignInUi.Address(""))
    val state: StateFlow<SignInUi> = current

    /** Starts from the address used last, if any. */
    fun prefill(server: String?) {
        current.value = SignInUi.Address(server.orEmpty())
    }

    fun address(text: String) {
        current.value = SignInUi.Address(text)
    }

    /**
     * Checks the typed address and signs in to the RomM there. One typed without a scheme is tried
     * over https; when that gets no answer, the player is asked before http, which isn't encrypted.
     */
    fun check() {
        val typed = (current.value as? SignInUi.Address)?.text ?: return
        val candidates = ServerAddress.candidates(typed)
        attempt(typed, candidates.firstOrNull(), httpOffer = candidates.getOrNull(1))
    }

    /** Tries the http address the player agreed to after https got no answer. */
    fun useHttp() {
        val address = current.value as? SignInUi.Address ?: return
        attempt(address.text, address.httpOffer?.toHttpUrlOrNull(), httpOffer = null)
    }

    private fun attempt(
        typed: String,
        server: HttpUrl?,
        httpOffer: HttpUrl?,
    ) {
        current.value = SignInUi.Address(typed, checking = true)
        scope.launch(Dispatchers.IO) {
            val result =
                server?.let { ServerCheck.check(runCancellable { graph.signInClient(it).heartbeat() }) }
                    ?: ServerCheckResult.Unreachable
            if (result == ServerCheckResult.Ok && server != null) {
                signIn(server)
            } else {
                val offer = httpOffer?.toString()?.takeIf { result == ServerCheckResult.Unreachable }
                current.value = SignInUi.Address(typed, result, httpOffer = offer)
            }
        }
    }

    fun newCode() {
        val server = (current.value as? SignInUi.Expired)?.server ?: return
        scope.launch(Dispatchers.IO) { ServerAddress.candidates(server).firstOrNull()?.let { signIn(it) } }
    }

    fun tryAgain() {
        val server = (current.value as? SignInUi.Denied)?.server ?: return
        current.value = SignInUi.Address(server)
    }

    private suspend fun signIn(server: HttpUrl) {
        val settings = graph.settings.read()
        val installId = settings.installId ?: InstallId.from(androidId)
        if (settings.installId == null) graph.settings.update { it.copy(installId = installId) }
        val signIn = DeviceSignIn(graph.signInClient(server), sleep = { delay(it) }, now = System::currentTimeMillis)
        val result =
            try {
                signIn.run(installId, deviceName, BuildConfig.VERSION_NAME, scopes()) { code ->
                    current.value = SignInUi.Code(code, ApprovalLink.of(server, code))
                }
            } catch (_: RommException) {
                current.value = SignInUi.Address(server.toString(), ServerCheckResult.Unreachable)
                return
            }
        current.value =
            when (result) {
                is SignInResult.SignedIn -> {
                    graph.account.signIn(result, server.toString(), deviceName)
                    SignInUi.Address(server.toString())
                }
                SignInResult.Expired -> SignInUi.Expired(server.toString())
                SignInResult.Denied -> SignInUi.Denied(server.toString())
            }
        if (result is SignInResult.SignedIn) onSignedIn()
    }
}
