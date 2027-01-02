package io.github.theprismsystem.savehalla.core.helper

/**
 * The app the helper serves, looked up again each time it matters: Android can give its user ID to another
 * app once it's uninstalled. While the package list can't be read, the last ID stands. An update keeps the
 * ID. So a package with a new one is another installation, maybe someone else's app, and isn't served.
 */
class AppPresence(
    private val startUid: Int,
    private val lookUp: () -> PackagesList.Lookup,
) {
    private var last: Int? = startUid

    /**
     * Whether the helper talks to a client connecting as [peerUid]: only SaveHalla itself. Anything else, root
     * and the shell included, could read and write emulator data as root. A stranger is refused without a
     * look at the package list, so it can't keep the helper busy with it.
     */
    fun serves(peerUid: Int): Boolean = peerUid == startUid && uid() == peerUid

    /** The app's user ID, or null once it's uninstalled, also when it was installed again. */
    @Synchronized
    fun uid(): Int? {
        when (val now = lookUp()) {
            is PackagesList.Lookup.Found -> if (now.uid != startUid) last = null
            PackagesList.Lookup.NotInstalled -> last = null
            is PackagesList.Lookup.Unreadable -> Unit
        }
        return last
    }
}
