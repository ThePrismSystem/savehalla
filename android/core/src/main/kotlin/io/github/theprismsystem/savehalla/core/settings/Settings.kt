package io.github.theprismsystem.savehalla.core.settings

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.core.retroarch.CoreAnswers
import io.github.theprismsystem.savehalla.core.share.SameSaves
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Everything SaveHalla remembers apart from the token, which the token vault keeps. */
@Serializable
data class Settings(
    val serverUrl: String? = null,
    val deviceName: String? = null,
    val deviceId: String? = null,
    /** [deviceId] of the last sign-in, kept after a sign-out. RomM gives each account another one. */
    val lastDeviceId: String? = null,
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
    /** Keep the save backups for good, not only for [SafetyCopies.KEEP_MS]. */
    val keepBackups: Boolean = false,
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
    /** When the sign-in ends, where the player set an end for it in RomM. */
    val signInEndsAtMs: Long? = null,
    /** The RetroArch cores the player said they use. */
    val coreAnswers: CoreAnswers = CoreAnswers(),
    /** Install new versions of SaveHalla without asking, and show what changed after. */
    val autoUpdate: Boolean = false,
    /** The games whose save is kept the same in all their emulators. */
    val sameSaves: SameSaves = SameSaves(),
) {
    /** Whether the sign-in ends within days of [now], so the player can sign in again before backups stop. */
    fun signInEndsSoon(now: Long): Boolean =
        signedIn != null && signInEndsAtMs?.let { it - now < SIGN_IN_WARNING_MS } == true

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
     *
     * [build] is the emulator's package. RomM keeps a number of versions per slot, so in one slot two
     * emulators would push out each other's. An earlier version left it out when only one was in use.
     */
    fun uploadSlot(
        deviceId: String,
        build: String? = null,
    ): String =
        if (mode == SyncMode.TWO_WAY) {
            SHARED_SLOT
        } else {
            val device = deviceName?.let { "$it (${deviceId.take(SLOT_ID_CHARS)})" } ?: deviceId
            listOfNotNull(device, build).joinToString(" ")
        }

    /**
     * The slots this device's saves of a game [pkg] plays go to in the current mode. In a backup these
     * are the device's slot of an earlier version, that of the build alone and, for alpha.1, the device name.
     */
    fun versionSlots(
        deviceId: String,
        pkg: String?,
    ): List<String> =
        if (mode == SyncMode.TWO_WAY) {
            listOf(SHARED_SLOT)
        } else {
            listOfNotNull(uploadSlot(deviceId), pkg?.let { uploadSlot(deviceId, it) }, deviceName)
        }

    /** [versionSlots] of both modes, the current one's first: a save made before a change of mode is still there. */
    fun allVersionSlots(
        deviceId: String,
        pkg: String?,
    ): List<String> =
        (listOf(this) + SyncMode.entries.map { copy(mode = it) })
            .flatMap { it.versionSlots(deviceId, pkg) }
            .distinct()

    /** The profile [pkg]'s saves are read from: the player's choice, else [own], which the emulator names. */
    fun profileOf(
        pkg: String,
        own: String?,
    ): String? = profiles[pkg] ?: own

    companion object {
        /** The choices the versions setting offers. Null is "No limit", which leaves it to RomM. */
        val KEEP_CHOICES: List<Int?> = listOf(null, 3, 5, 10, 20, 50)

        private const val SIGN_IN_WARNING_MS = 7L * 24 * 60 * 60 * 1000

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

/**
 * Backup only uploads, and changes a save on the device only when the player restores one or uses one in another
 * emulator. Two-way sync also brings newer saves in RomM back to the device.
 */
@Serializable
enum class SyncMode {
    @SerialName("BACKUP_ONLY")
    BACKUP_ONLY,

    @SerialName("TWO_WAY")
    TWO_WAY,
}

/**
 * The watch that tells the helper these settings' emulators and holds. One that [definitions] don't have is left out:
 * its package can be another app's now.
 */
fun Settings.watchRequest(
    id: Long,
    definitions: List<EmulatorDefinition>,
): Watch {
    val known = copy(watched = watched.filter { definitions.forPackage(it) != null }.toSet())
    return Watch(id, known.watched.toList(), known.holds)
}
