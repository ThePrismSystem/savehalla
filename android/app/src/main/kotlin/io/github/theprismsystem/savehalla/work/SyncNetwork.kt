package io.github.theprismsystem.savehalla.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.NetworkType
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.sync.NetworkChanges
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Any network that RomM may answer on. [NetworkType.CONNECTED] would also ask that Android has reached the internet
 * there, which a home network without internet never passes. As with that type, a VPN counts.
 */
@DeviceOnly
internal fun rommNetwork(): Constraints {
    val request =
        NetworkRequest
            .Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            .build()
    return Constraints.Builder().setRequiredNetworkRequest(request, NetworkType.CONNECTED).build()
}

/** Whether a sync would start now, as [rommNetwork] says. */
@DeviceOnly
internal fun Context.hasRommNetwork(): Boolean = has(NetworkCapabilities.NET_CAPABILITY_INTERNET)

/** Whether the network asks for a sign-in first, as in a hotel. Its page would answer in place of RomM. */
@DeviceOnly
internal fun Context.isBehindSignIn(): Boolean = has(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)

/**
 * Whether Android reached the internet on this network. It hasn't at home without internet, and for the first seconds
 * on any network, when it doesn't know of a sign-in page yet.
 */
@DeviceOnly
internal fun Context.isNetworkProven(): Boolean = has(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

/** Whether RomM itself answers, asked without the token, which a sign-in page could take for itself. */
@DeviceOnly
internal suspend fun SyncGraph.isRommThere(): Boolean =
    try {
        settings
            .read()
            .serverUrl
            ?.toHttpUrlOrNull()
            ?.let { signInClient(it).heartbeat() } != null
    } catch (_: RommException) {
        false
    }

@DeviceOnly
private fun Context.has(capability: Int): Boolean {
    val networks = getSystemService(ConnectivityManager::class.java)
    return networks.getNetworkCapabilities(networks.activeNetwork)?.hasCapability(capability) == true
}

/** While the app's process lives, tries the syncs that wait again when the device gets on another network. */
@DeviceOnly
internal fun tryAgainOnNewNetworks(context: Context) {
    val networks = context.getSystemService(ConnectivityManager::class.java)
    val changes = NetworkChanges(networks.activeNetwork?.networkHandle.takeUnless { context.isBehindSignIn() })
    networks.registerDefaultNetworkCallback(
        object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(
                network: Network,
                capabilities: NetworkCapabilities,
            ) {
                val captive = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
                if (changes.isWorthATry(network.networkHandle, captive, SystemClock.elapsedRealtime())) {
                    SyncEmulatorWorker.tryAgain(context)
                }
            }
        },
    )
}
