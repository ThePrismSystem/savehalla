package io.github.theprismsystem.savehalla.ui.setup

import android.util.Log
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.account.AccountRepository
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.signin.ApprovalLink
import io.github.theprismsystem.savehalla.core.signin.DeviceSignIn
import io.github.theprismsystem.savehalla.core.signin.InstallId
import io.github.theprismsystem.savehalla.core.signin.ServerAddress
import io.github.theprismsystem.savehalla.core.signin.ServerCheck
import io.github.theprismsystem.savehalla.core.signin.ServerCheckResult
import io.github.theprismsystem.savehalla.core.signin.SignInResult
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import kotlin.coroutines.CoroutineContext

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

    /** The check or sign-in under way. It ends when the address changes or its screen closes. */
    private var job: Job? = null

    fun cancel() {
        job?.cancel()
    }

    /** Does [work], and goes back to the address [typed] when it can't read or write a file. */
    private fun start(
        typed: String,
        work: suspend CoroutineScope.() -> Unit,
    ) {
        cancel()
        job =
            scope.launch(Dispatchers.IO) {
                try {
                    work()
                } catch (e: IOException) {
                    current.show(coroutineContext, SignInUi.Address(typed))
                    throw e
                }
            }
    }

    /** Starts from the address used last, if any. */
    fun prefill(server: String?) {
        cancel()
        current.value = SignInUi.Address(server.orEmpty())
    }

    fun address(text: String) {
        cancel()
        current.value = SignInUi.Address(text)
    }

    /**
     * Checks the typed address and signs in to the RomM there. One typed without a scheme is tried
     * over https. When that gets no answer, the player is asked before http, which isn't encrypted.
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
        cancel()
        current.value = SignInUi.Address(typed, checking = true)
        start(typed) {
            val result =
                server?.let { address -> ServerCheck.find(address) { graph.signInClient(it).heartbeat() } }
                    ?: ServerCheckResult.Unreachable
            if (result is ServerCheckResult.Ok) {
                signIn(result.address)
            } else {
                val offer = httpOffer?.toString()?.takeIf { result == ServerCheckResult.Unreachable }
                current.show(coroutineContext, SignInUi.Address(typed, result, httpOffer = offer))
            }
        }
    }

    fun newCode() {
        val server = (current.value as? SignInUi.Expired)?.server ?: return
        start(server) { ServerAddress.candidates(server).firstOrNull()?.let { signIn(it) } }
    }

    fun tryAgain() {
        val server = (current.value as? SignInUi.Denied)?.server ?: return
        current.value = SignInUi.Address(server)
    }

    private suspend fun signIn(server: HttpUrl) {
        val context = currentCoroutineContext()
        val settings = graph.settings.read()
        val installId = settings.installId ?: InstallId.from(androidId)
        if (settings.installId == null) graph.settings.update { it.copy(installId = installId) }
        val signIn = DeviceSignIn(graph.signInClient(server), sleep = { delay(it) }, now = System::currentTimeMillis)
        val result =
            try {
                signIn.run(installId, deviceName, BuildConfig.VERSION_NAME, scopes()) { code ->
                    current.show(context, SignInUi.Code(code, ApprovalLink.of(server, code)))
                }
            } catch (e: RommException) {
                current.show(context, SignInUi.Address(server.toString(), ServerCheck.signInFailure(e)))
                return
            }
        context.ensureActive()
        val isKept = result is SignInResult.SignedIn && graph.account.keep(result, server, deviceName)
        current.show(
            context,
            when (result) {
                is SignInResult.SignedIn ->
                    SignInUi.Address(server.toString(), if (isKept) null else ServerCheckResult.NotKept)
                is SignInResult.Lacks ->
                    SignInUi.Address(server.toString(), ServerCheckResult.Lacks(result.permissions))
                SignInResult.Expired -> SignInUi.Expired(server.toString())
                SignInResult.Denied -> SignInUi.Denied(server.toString())
            },
        )
        if (isKept) onSignedIn()
    }
}

/** Stores the sign-in. False when the keystore or the storage can't take it. */
private fun AccountRepository.keep(
    result: SignInResult.SignedIn,
    server: HttpUrl,
    deviceName: String,
): Boolean =
    try {
        signIn(result, server.toString(), deviceName)
        true
    } catch (e: IOException) {
        Log.w("signin", "Couldn't keep the sign-in: ${e.forLog()}")
        false
    }

/** Shows [ui] unless [context]'s job was cancelled, also when that happens just now. */
private fun MutableStateFlow<SignInUi>.show(
    context: CoroutineContext,
    ui: SignInUi,
) {
    update { if (context.isActive) ui else it }
    context.ensureActive()
}
