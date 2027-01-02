package io.github.theprismsystem.savehalla.helper

/** Names the app and its root helper share. The socket is named after the app's package. The rest are fixed. */
object HelperNames {
    const val WAKE_ACTION = "io.github.theprismsystem.savehalla.EMULATOR_CLOSED"
    const val WAKE_PACKAGE_EXTRA = "package"
    const val HOLD_ACTION = "io.github.theprismsystem.savehalla.EMULATOR_HELD"
    const val WAKE_PID_EXTRA = "pid"

    /** When the hold began, in the device's milliseconds. */
    const val WAKE_AT_EXTRA = "at"

    /** Whether the held process ran before this start. */
    const val WAKE_WARM_EXTRA = "warm"
    const val WAKE_RECEIVER = "io.github.theprismsystem.savehalla.work.WakeReceiver"

    /** The helper's log tag, for `logcat -s`. */
    const val LOG_TAG = "SaveHallaHelper"

    /** Where the helper notes what it holds. Only root writes in /dev, and a restart of the device empties it. */
    fun holdRecord(appPackage: String): String = "/dev/$appPackage.held"

    /** The abstract socket the helper listens on. Debug and release builds each get their own. */
    fun socket(appPackage: String): String = "$appPackage.helper"
}
