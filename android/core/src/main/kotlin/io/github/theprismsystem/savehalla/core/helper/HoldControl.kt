package io.github.theprismsystem.savehalla.core.helper

/** The emulators the helper holds as they start, as the app's [Ack] and [Resume] reach them. */
interface HoldControl {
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
}
