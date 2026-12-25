package io.github.theprismsystem.savehalla.core.helper

/**
 * The app the helper serves, looked up again each time it matters: Android can give its user ID to another
 * app once it's uninstalled. While the package list can't be read, the last ID stands.
 */
class AppPresence(
    startUid: Int,
    private val lookUp: () -> PackagesList.Lookup,
) {
    private var last: Int? = startUid

    /** The app's user ID, or null once it's uninstalled. */
    @Synchronized
    fun uid(): Int? {
        when (val now = lookUp()) {
            is PackagesList.Lookup.Found -> last = now.uid
            PackagesList.Lookup.NotInstalled -> last = null
            is PackagesList.Lookup.Unreadable -> Unit
        }
        return last
    }
}
