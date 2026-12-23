package io.github.theprismsystem.savehalla.service

import io.github.theprismsystem.savehalla.DeviceOnly

/** Emulators the status service last saw running, for the 6-hour check; empty when the service isn't running. */
@DeviceOnly
object RunningEmulators {
    @Volatile
    var packages: Set<String> = emptySet()
}
