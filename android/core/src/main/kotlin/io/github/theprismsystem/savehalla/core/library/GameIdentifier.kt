package io.github.theprismsystem.savehalla.core.library

/** Reads which game a file is; sigil on the device. */
interface GameIdentifier {
    /** The game in the file at [path], or null when it can't be told. [platform] is a sigil slug, or null to guess. */
    fun identify(
        path: String,
        platform: String?,
    ): GameIdentity?
}
