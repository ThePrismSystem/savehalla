package io.github.theprismsystem.savehalla.core.helper

/**
 * Whether the helper sees [pkg] running. Any answer but a list counts [pkg] as running, so nothing is
 * written under an emulator that has its saves open.
 */
suspend fun HelperSession.sees(pkg: String): Boolean = sees(setOf(pkg))

/** As [sees], for any of [pkgs]. */
suspend fun HelperSession.sees(pkgs: Set<String>): Boolean = sees(pkgs, end = false)

/**
 * As [sees], right before saves of [pkgs] are written. It also ends the process Android kept of one that closed,
 * which would go on with the save it read before.
 */
suspend fun HelperSession.seesBeforeWrite(pkgs: Set<String>): Boolean = sees(pkgs, end = true)

/**
 * As [seesBeforeWrite], while the helper holds the process [held] of one of [pkgs]. That one hasn't read a save yet,
 * but another process of the same emulator can have a game open.
 */
suspend fun HelperSession.seesBesides(
    held: Int,
    pkgs: Set<String>,
): Boolean = sees(pkgs, end = true, besides = held)

private suspend fun HelperSession.sees(
    pkgs: Set<String>,
    end: Boolean,
    besides: Int? = null,
): Boolean =
    (call { Running(it, pkgs.toList(), end, besides) }.first as? RunningPackages)?.packages?.any { it in pkgs } ?: true
