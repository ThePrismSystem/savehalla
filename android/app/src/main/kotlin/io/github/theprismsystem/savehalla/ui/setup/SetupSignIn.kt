package io.github.theprismsystem.savehalla.ui.setup

import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.core.romm.RommException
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

    /** Checks the typed address, trying https then http when it has no scheme, and signs in to the first RomM. */
    fun check() {
        val typed = (current.value as? SignInUi.Address)?.text ?: return
        current.value = SignInUi.Address(typed, checking = true)
        scope.launch(Dispatchers.IO) {
            var result: ServerCheckResult = ServerCheckResult.Unreachable
            var server: HttpUrl? = null
            for (candidate in ServerAddress.candidates(typed)) {
                result = ServerCheck.check(runCatching { graph.signInClient(candidate).heartbeat() })
                server = candidate
                if (result != ServerCheckResult.Unreachable) break
            }
            if (result == ServerCheckResult.Ok && server != null) {
                signIn(server)
            } else {
                current.value = SignInUi.Address(typed, result)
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
                    val link = server.resolve(code.verificationPath)?.toString() ?: code.verificationPath
                    val qrLink = server.resolve(code.verificationPathComplete)?.toString() ?: link
                    current.value = SignInUi.Code(code, link, qrLink)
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
