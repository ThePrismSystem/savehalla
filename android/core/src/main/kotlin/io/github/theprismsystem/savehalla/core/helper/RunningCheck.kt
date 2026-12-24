package io.github.theprismsystem.savehalla.core.helper

/**
 * Whether the helper sees [pkg] running. Any answer but a list counts [pkg] as running, so nothing is
 * written under an emulator that has its saves open.
 */
suspend fun HelperSession.sees(pkg: String): Boolean =
    (call { Running(it, listOf(pkg)) }.first as? RunningPackages)?.packages?.contains(pkg) ?: true
