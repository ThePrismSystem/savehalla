package io.github.theprismsystem.savehalla.core.helper

/**
 * Whether the helper sees [pkg] running. Any answer but a list counts [pkg] as running, so nothing is
 * written under an emulator that has its saves open.
 */
suspend fun HelperSession.sees(pkg: String): Boolean = sees(setOf(pkg))

/** As [sees], for any of [pkgs]. */
suspend fun HelperSession.sees(pkgs: Set<String>): Boolean =
    (call { Running(it, pkgs.toList()) }.first as? RunningPackages)?.packages?.any { it in pkgs } ?: true
