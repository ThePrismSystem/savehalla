package io.github.theprismsystem.savehalla.core.helper

/** The helper's view of the watched emulators, for the app's [Running], [Ack], [Resume] and [AllowOverlay]. */
interface EmulatorControl {
    /** The watched packages with a process alive. */
    fun running(): Set<String>

    /** Keeps [pkg]'s process held while the app asks RomM; false when it isn't held any more. */
    fun ack(
        pkg: String,
        pid: Int,
    ): Boolean

    /** Lets [pkg]'s held process run again; does nothing when it isn't held. */
    fun resume(
        pkg: String,
        pid: Int,
    )

    /** Lets every held process run again, before the helper stops. */
    fun releaseAll()

    /** Lets the helper's own app draw over the emulators, for the launch popup. */
    fun allowOverlay()
}
