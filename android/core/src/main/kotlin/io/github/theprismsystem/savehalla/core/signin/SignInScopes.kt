package io.github.theprismsystem.savehalla.core.signin

/** What SaveHalla asks RomM to allow when it signs in. */
object SignInScopes {
    private val SYNC =
        listOf(
            "me.read",
            "roms.read",
            "platforms.read",
            "assets.read",
            "assets.write",
            "devices.read",
            "devices.write",
        )
    private const val WRITE_ROMS = "roms.write"
    private const val RUN_TASKS = "tasks.run"

    /** Syncing saves; with [uploadGames], also sending game files and asking RomM to scan for them. */
    fun of(uploadGames: Boolean): List<String> = if (uploadGames) SYNC + WRITE_ROMS + RUN_TASKS else SYNC

    /** Uploads need RomM to accept game files; without the scan, RomM finds them at its own next scan. */
    fun allowUploads(granted: Set<String>): Boolean = WRITE_ROMS in granted
}
