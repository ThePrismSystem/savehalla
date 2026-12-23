package io.github.theprismsystem.savehalla.core.helper

/**
 * Whether the helper sees [pkg] running. Watching [pkg] first makes a helper that has only just
 * started look at the processes already running. Any answer but a list counts [pkg] as running, so
 * nothing is written under an emulator that has its saves open.
 */
suspend fun HelperSession.sees(pkg: String): Boolean {
    call { Watch(it, listOf(pkg), emptyList()) }
    return (call { Running(it) }.first as? RunningPackages)?.packages?.contains(pkg) ?: true
}
