package io.github.theprismsystem.savehalla.core.launch

/**
 * Whether the launch popup may offer RomM's saves for a held emulator. A process that ran before this start,
 * as [warm] says, can still write the save it has in memory over them. So can one of [others], the
 * emulators that use the same folder, which [running] looks for. [canShow] is asked last, as it can give the
 * app the permission for the popup.
 */
suspend fun mayOfferPull(
    warm: Boolean,
    others: Set<String>,
    running: suspend (Set<String>) -> Boolean,
    canShow: suspend () -> Boolean,
): Boolean = !warm && (others.isEmpty() || !running(others)) && canShow()
