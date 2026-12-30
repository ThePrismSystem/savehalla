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
