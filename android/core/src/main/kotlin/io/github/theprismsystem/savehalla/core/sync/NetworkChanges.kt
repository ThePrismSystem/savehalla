package io.github.theprismsystem.savehalla.core.sync

/**
 * Tells when to try the syncs again that wait for RomM: once the device is on another network than [current], the
 * one at the start. Each try starts their waits over, so [EVERY_MS] pass between two on a device that changes its
 * network all the time. Their own waits are about as short until then.
 */
class NetworkChanges(
    private var current: Long?,
) {
    private var triedAtMs: Long? = null

    /** Whether to try now, on [network]. One that is [captive] asks for a sign-in first and reaches no RomM yet. */
    @Synchronized
    fun isWorthATry(
        network: Long,
        captive: Boolean,
        nowMs: Long,
    ): Boolean {
        if (captive) {
            // Android sees this only some seconds after it gave the network out, so that try was in vain.
            current = null
            triedAtMs = null
        }
        if (captive || network == current) return false
        current = network
        val isSoon = triedAtMs?.let { nowMs - it < EVERY_MS } == true
        if (!isSoon) triedAtMs = nowMs
        return !isSoon
    }

    companion object {
        const val EVERY_MS = 15L * 60 * 1000
    }
}
