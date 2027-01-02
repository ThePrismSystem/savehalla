package io.github.theprismsystem.savehalla.core.romm

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import java.io.File

/** RomM's [version], and the address it answered at, which a redirect can make https. */
data class Heartbeat(
    val version: String,
    val address: HttpUrl,
)

/** A device sign-in in progress: the player approves [userCode] in RomM while the app polls. */
data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationPathComplete: String,
    val expiresIn: Int,
    val interval: Int,
)

sealed interface TokenPoll {
    data object Pending : TokenPoll

    /** Polled too soon. Wait longer before the next poll. */
    data object SlowDown : TokenPoll

    data object Denied : TokenPoll

    data object Expired : TokenPoll

    /** [scopes] are what the player approved, which can be fewer than were asked for. */
    data class Granted(
        val token: String,
        val deviceId: String,
        val expiresAt: String?,
        val scopes: Set<String>,
    ) : TokenPoll
}

data class RommPlatform(
    val id: Int,
    val slug: String,
    val name: String,
    /** How many games RomM says it has. */
    val romCount: Int = 0,
)

data class RomPage(
    val items: List<CatalogRom>,
    /** RomM sometimes leaves it out. */
    val total: Int?,
)

/** A game in RomM, with every hash RomM holds for it and its files, in lower case. */
@Serializable
data class CatalogRom(
    val id: Int,
    val name: String?,
    val fsName: String,
    val platformSlug: String,
    val titleId: String?,
    val regions: List<String>,
    val revision: String?,
    val hashes: Set<String>,
    /** The sizes of its files. None in a copy read before they were kept. */
    val sizes: Set<Long> = emptySet(),
    /** False once RomM no longer finds its file, and for a game the player only noted as owned. */
    val hasFile: Boolean = true,
)

/** The name SaveHalla shows for this game: RomM's name for it, else its file name. */
val CatalogRom.title: String get() = name ?: fsName

/** A save to upload. [keep] is how many versions RomM keeps in the slot, or null for RomM's own limit. */
data class SaveUpload(
    val romId: Int,
    val emulator: String,
    val emulatorVersion: String,
    val slot: String,
    val deviceId: String,
    val contentHash: String,
    val keep: Int?,
    val fileName: String,
    val body: File,
    /** Replace the slot's save even when another device saved to it since this one last synced. */
    val overwrite: Boolean = false,
    val played: Played? = null,
    /** As [RommSave.isShared]. */
    val isShared: Boolean = false,
)

data class StateUpload(
    val romId: Int,
    val emulator: String,
    val emulatorVersion: String,
    val deviceId: String,
    val fileName: String,
    val body: File,
    /** The emulator that made the state, where others of the same layout cannot load it. */
    val maker: String? = null,
)

data class RommSave(
    val id: Int,
    val fileName: String,
    val slot: String?,
    val updatedAt: String,
    val contentHash: String?,
    val romId: Int,
    /** The sigil layout ID the save was uploaded with. */
    val emulator: String?,
    val originDeviceId: String?,
    /** The name of the device it came from, where RomM's list of the save's syncs gives one. */
    val originDeviceName: String? = null,
    /** The size of the uploaded file. */
    val sizeBytes: Long? = null,
    /** When and where it was played, where the upload said so. */
    val played: Played? = null,
    /** The devices that had this save: they sent it or downloaded it. */
    val syncedBy: Set<String> = emptySet(),
    /**
     * Its device keeps the save of the game the same in all emulators, so it came after the newest save of any of them
     * that the device had. Without this, it may be another playthrough in another emulator.
     */
    val isShared: Boolean = false,
) {
    companion object {
        /** Tells [isShared] as a label, which RomM's own pages show too. */
        internal const val SHARED = "Same save in all emulators"
    }
}

/** The order in which RomM got saves, the newest last. RomM itself compares the IDs of two with the same time too. */
internal val NEWEST_LAST: Comparator<RommSave> = compareBy({ it.updatedAt }, { it.id })

/** RomM keeps one state per file name and game, and replaces it when that name is uploaded again. */
data class RommState(
    val id: Int,
    val fileName: String,
    val updatedAt: String,
    val romId: Int,
    /** RomM's own hash of the file, not one SaveHalla computes. */
    val contentHash: String?,
    val emulator: String?,
    val originDeviceId: String?,
    /** [StateUpload.maker], which RomM keeps as the core. Null for a state from an earlier version. */
    val maker: String? = null,
    val sizeBytes: Long? = null,
) {
    /** What tells this upload of the state from the next: RomM's hash, or without one, its ID and time. */
    val version: String get() = contentHash ?: "$id@$updatedAt"
}
