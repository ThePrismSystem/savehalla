package io.github.theprismsystem.savehalla.core.helper

/**
 * What the helper does on the device as root for the app's control requests: [Running], [Ack],
 * [Resume] and [AllowOverlay] about the watched emulators, and [SetBootLine] for the boot script.
 */
interface EmulatorControl {
    /** Whether [pkg] is one the app may name: an emulator SaveHalla has a definition for, or the app itself. */
    fun knows(pkg: String): Boolean

    /** Whether the helper sees other apps' private folders. Started in an app's view of the storage, it doesn't. */
    fun seesApps(): Boolean

    /**
     * The watched packages that are open, after also watching [look]. With [end] it ends what is left of those in
     * [look] that closed, so that they read their saves again at the next start. A package whose only process is
     * [besides] isn't open.
     */
    fun running(
        look: Collection<String>,
        end: Boolean,
        besides: Int?,
    ): Set<String>

    /** Keeps [pkg]'s process held while the app asks RomM. False when it isn't held any more. */
    fun ack(
        pkg: String,
        pid: Int,
    ): Boolean

    /** Lets [pkg]'s held process run again. Does nothing when it isn't held. */
    fun resume(
        pkg: String,
        pid: Int,
    )

    /** Lets every held process run again, before the helper stops. */
    fun releaseAll()

    /** The folders the player gave [pkg] access to, or null when Android doesn't say. */
    fun grants(pkg: String): FolderGrants?

    /** Lets the helper's own app draw over the emulators, for the launch popup. */
    fun allowOverlay(): Boolean

    /** Adds or removes the helper's line in the firmware's boot script. False when there is none. */
    fun setBootLine(enabled: Boolean): Boolean
}
