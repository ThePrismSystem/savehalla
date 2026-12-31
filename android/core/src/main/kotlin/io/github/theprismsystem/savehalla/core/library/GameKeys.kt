package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.match.PlatformSlugs

/**
 * The key that Switch emulators read a game's header with, from the key file the player gave one of them. The
 * header has the game's ID. Only this one key is taken, and it's kept in memory alone: nothing writes it to a
 * file, a log or RomM.
 */
class GameKeys {
    /** The line of the key file, as sigil reads it. Null until an emulator has one. */
    @Volatile
    var header: String? = null
        private set

    /** Takes the header key from [file], the text of an emulator's prod.keys. Without one there, nothing changes. */
    fun offer(file: String?) {
        file?.let(HEADER::find)?.let { header = "header_key = ${it.groupValues[1]}" }
    }

    /** Whether a game of [platform] that gave no ID before may give one with the key. */
    fun mayOpen(platform: String?): Boolean = header != null && platform != null && PlatformSlugs.same(platform, SWITCH)

    private companion object {
        const val SWITCH = "switch"
        val HEADER = Regex("^\\s*header_key\\s*=\\s*([0-9a-fA-F]{64})\\s*$", RegexOption.MULTILINE)
    }
}
