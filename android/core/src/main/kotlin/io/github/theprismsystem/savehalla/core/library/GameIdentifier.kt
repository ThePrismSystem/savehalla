package io.github.theprismsystem.savehalla.core.library

/** Reads which game a file is. On the device this is sigil. */
interface GameIdentifier {
    /** Changes when a newer identifier may tell games this one couldn't. */
    val version: String

    /**
     * The game in the file at [path], or null when it can't be told. [platform] is a sigil slug, or null to
     * guess. A file that can't be read throws an [java.io.IOException].
     */
    fun identify(
        path: String,
        platform: String?,
    ): GameIdentity?
}

/**
 * The first of [candidates] the file at [path] reads as, with the game. With none, the platform
 * when there's only one candidate.
 */
fun GameIdentifier.firstMatch(
    path: String,
    candidates: List<String>,
): Pair<String?, GameIdentity?> {
    val found = candidates.firstNotNullOfOrNull { platform -> identify(path, platform)?.let { platform to it } }
    return (found?.first ?: candidates.singleOrNull()) to found?.second
}
