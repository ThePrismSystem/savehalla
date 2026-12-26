package io.github.theprismsystem.savehalla.core.settings

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.helper.Watch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Everything SaveHalla remembers apart from the token, which the token vault keeps. */
@Serializable
data class Settings(
    val serverUrl: String? = null,
    val deviceName: String? = null,
    val deviceId: String? = null,
    /**
     * Made at the first sign-in from a hash of Android's ID for this app (random when there is
     * none). It is kept across sign-outs, so RomM sees the same device.
     */
    val installId: String? = null,
    /** RomM stopped accepting the token. Uploads wait until the player signs in again. */
    val signedOut: Boolean = false,
    val backupStarted: Boolean = false,
    val notification: NotificationMode = NotificationMode.ALWAYS,
    /** Versions RomM keeps per slot. Null leaves it to RomM's own limit. */
    val keepVersions: Int? = 10,
    val startAtBoot: Boolean = true,
    val starter: String? = null,
    val gameFolders: List<String> = emptyList(),
    /** The game folders each watched emulator's own settings name, as its last sync read them. */
    val emulatorFolders: Map<String, List<String>> = emptyMap(),
    val watched: Set<String> = emptySet(),
    /** Emulator package to the profile its saves are read from, for emulators with profiles. */
    val profiles: Map<String, String> = emptyMap(),
    val mode: SyncMode = SyncMode.BACKUP_ONLY,
    /** Send RomM the games it lacks. On only while the last sign-in got permission for it. */
    val uploadGames: Boolean = false,
    /** What RomM allowed at the last sign-in. */
    val scopes: Set<String> = emptySet(),
) {
    /** The platforms of the emulators the player watches. */
    fun watchedPlatforms(definitions: List<EmulatorDefinition>): Set<String> =
        definitions.filter { definition -> definition.packages.any { it in watched } }.flatMap { it.platforms }.toSet()

    /** Where the sign-in stands. */
    val account: Account
        get() {
            val device = deviceId
            val server = serverUrl
            return when {
                device == null -> Account.SignedOut(server)
                signedOut -> Account.TokenRefused(server, device)
                server == null -> Account.SignedOut(null)
                else -> Account.SignedIn(server, device, scopes)
            }
        }

    /** The account, when it is signed in and RomM still takes its token. */
    val signedIn: Account.SignedIn? get() = account as? Account.SignedIn

    /** Whether a closed [pkg] gets its saves uploaded: backup started, signed in, and the emulator watched. */
    fun backsUp(pkg: String): Boolean = backupStarted && signedIn != null && pkg in watched

    /** Whether newer saves in RomM come back to [pkg]: [backsUp] in two-way sync. */
    fun pullsFor(pkg: String): Boolean = backsUp(pkg) && mode == SyncMode.TWO_WAY

    /** The watched emulators the helper holds as they start, so RomM can be asked first: those it [pullsFor]. */
    val holds: List<String> get() = watched.filter(::pullsFor).sorted()

    /**
     * The slot uploads go to. In two-way sync it is the shared one. Otherwise it is named after
     * this device, with the start of its ID. So two devices with the same name don't share it, and
     * a backup never replaces a save another device made.
     */
    fun uploadSlot(deviceId: String): String =
        when {
            mode == SyncMode.TWO_WAY -> SHARED_SLOT
            deviceName != null -> "$deviceName (${deviceId.take(SLOT_ID_CHARS)})"
            else -> deviceId
        }

    /** The slots a game's versions are listed from: [uploadSlot] and, for alpha.1 backups, the device name alone. */
    fun versionSlots(deviceId: String): List<String> =
        listOfNotNull(uploadSlot(deviceId), deviceName.takeIf { mode == SyncMode.BACKUP_ONLY })

    companion object {
        /** The choices the versions setting offers. Null is "No limit", which leaves it to RomM. */
        val KEEP_CHOICES: List<Int?> = listOf(null, 3, 5, 10, 20, 50)

        /** The slot Argosy and RomM's own device sync treat as a game's current save. */
        const val SHARED_SLOT = "autosave"

        /** How much of the device ID a backup slot's name carries. */
        private const val SLOT_ID_CHARS = 8
    }
}

// Stored in settings.json by these names: renaming a constant keeps its @SerialName.
@Serializable
enum class NotificationMode {
    @SerialName("ALWAYS")
    ALWAYS,

    @SerialName("WHEN_NEEDED")
    WHEN_NEEDED,
}

/** Backup only uploads. Two-way sync also brings newer saves in RomM back to the device. */
@Serializable
enum class SyncMode {
    @SerialName("BACKUP_ONLY")
    BACKUP_ONLY,

    @SerialName("TWO_WAY")
    TWO_WAY,
}

/** The watch that tells the helper these settings' emulators and holds. */
fun Settings.watchRequest(id: Long): Watch = Watch(id, watched.toList(), holds)
