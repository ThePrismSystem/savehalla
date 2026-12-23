package io.github.theprismsystem.savehalla.core.settings

import kotlinx.serialization.Serializable

/** Everything SaveHalla remembers apart from the token, which the token vault keeps. */
@Serializable
data class Settings(
    val serverUrl: String? = null,
    val deviceName: String? = null,
    val deviceId: String? = null,
    /** A random ID made at the first sign-in and kept across sign-outs, so RomM sees the same device. */
    val installId: String? = null,
    /** RomM stopped accepting the token; uploads wait until the player signs in again. */
    val signedOut: Boolean = false,
    val backupStarted: Boolean = false,
    val notification: NotificationMode = NotificationMode.ALWAYS,
    /** Versions RomM keeps per slot; null turns cleanup off. */
    val keepVersions: Int? = 10,
    val startAtBoot: Boolean = true,
    val starter: String? = null,
    val gameFolders: List<String> = emptyList(),
    val watched: Set<String> = emptySet(),
    /** Emulator package to the profile its saves are read from, for emulators with profiles. */
    val profiles: Map<String, String> = emptyMap(),
) {
    /** Whether a closed [pkg] gets its saves uploaded: backup started, signed in, and the emulator watched. */
    fun backsUp(pkg: String): Boolean = backupStarted && deviceId != null && !signedOut && pkg in watched

    companion object {
        /** The choices the versions setting offers; null is "Off". */
        val KEEP_CHOICES: List<Int?> = listOf(null, 3, 5, 10, 20, 50)
    }
}

enum class NotificationMode { ALWAYS, WHEN_NEEDED }
