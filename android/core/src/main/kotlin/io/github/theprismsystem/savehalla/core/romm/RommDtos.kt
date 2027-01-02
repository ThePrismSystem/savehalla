package io.github.theprismsystem.savehalla.core.romm

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// RomM 5.5's JSON, read with unknown keys ignored.

@Serializable
internal data class HeartbeatDto(
    @SerialName("SYSTEM") val system: SystemDto,
)

@Serializable
internal data class SystemDto(
    @SerialName("VERSION") val version: String,
)

@Serializable
internal data class DeviceInitDto(
    @SerialName("client_device_identifier") val identifier: String,
    val name: String,
    val client: String,
    val platform: String,
    @SerialName("client_version") val clientVersion: String,
    @SerialName("requested_scopes") val scopes: List<String>,
)

@Serializable
internal data class DeviceCodeDto(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_path_complete") val verificationPathComplete: String,
    @SerialName("expires_in") val expiresIn: Int,
    val interval: Int,
)

@Serializable
internal data class DeviceTokenRequestDto(
    @SerialName("device_code") val deviceCode: String,
)

@Serializable
internal data class DeviceTokenDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("expires_at") val expiresAt: String? = null,
    val scopes: List<String>,
)

@Serializable
internal data class ErrorDto(
    val detail: JsonElement? = null,
)

@Serializable
internal data class PlatformDto(
    val id: Int,
    val slug: String,
    val name: String,
    @SerialName("rom_count") val romCount: Int = 0,
)

@Serializable
internal data class RomPageDto(
    val items: List<RomDto>,
    val total: Int? = null,
)

@Serializable
internal data class HashesDto(
    @SerialName("crc_hash") val crc: String? = null,
    @SerialName("md5_hash") val md5: String? = null,
    @SerialName("sha1_hash") val sha1: String? = null,
    @SerialName("file_size_bytes") val sizeBytes: Long? = null,
)

@Serializable
internal data class RomDto(
    val id: Int,
    val name: String? = null,
    @SerialName("fs_name") val fsName: String,
    @SerialName("platform_slug") val platformSlug: String,
    @SerialName("title_id") val titleId: String? = null,
    val regions: List<String> = emptyList(),
    val revision: String? = null,
    @SerialName("crc_hash") val crc: String? = null,
    @SerialName("md5_hash") val md5: String? = null,
    @SerialName("sha1_hash") val sha1: String? = null,
    val files: List<HashesDto> = emptyList(),
    @SerialName("fs_size_bytes") val sizeBytes: Long? = null,
    @SerialName("missing_from_fs") val missing: Boolean = false,
    @SerialName("is_physical") val physical: Boolean = false,
) {
    fun toCatalogRom(): CatalogRom {
        val hashes = (listOf(crc, md5, sha1) + files.flatMap { listOf(it.crc, it.md5, it.sha1) }).filterNotNull()
        return CatalogRom(
            id,
            name,
            fsName,
            platformSlug,
            titleId,
            regions,
            revision,
            hashes.filter { it.isNotBlank() }.map { it.lowercase() }.toSet(),
            (files.map { it.sizeBytes } + sizeBytes).filterNotNull().toSet(),
            hasFile = !missing && !physical,
        )
    }
}

@Serializable
internal data class SaveDto(
    val id: Int,
    @SerialName("file_name") val fileName: String,
    val slot: String? = null,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("content_hash") val contentHash: String? = null,
    @SerialName("rom_id") val romId: Int,
    val emulator: String? = null,
    @SerialName("file_size_bytes") val sizeBytes: Long? = null,
    @SerialName("origin_device_id") val originDeviceId: String? = null,
    /** Each device that synced the save, listed when the request names a device. */
    @SerialName("device_syncs") val deviceSyncs: List<DeviceSyncDto> = emptyList(),
    val labels: List<String>? = null,
) {
    fun toSave() =
        RommSave(
            id,
            fileName,
            slot,
            updatedAt,
            contentHash,
            romId,
            emulator,
            originDeviceId,
            deviceSyncs.firstOrNull { it.deviceId == originDeviceId }?.deviceName,
            sizeBytes,
            Played.from(labels.orEmpty()),
            deviceSyncs.filter { it.hadSave(updatedAt) }.map { it.deviceId }.toSet(),
            RommSave.SHARED in labels.orEmpty(),
        )
}

@Serializable
internal data class LabelsDto(
    val labels: List<String>,
)

@Serializable
internal data class HadDto(
    @SerialName("device_id") val deviceId: String,
)

@Serializable
internal data class DeviceSyncDto(
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_name") val deviceName: String? = null,
    @SerialName("is_current") val isCurrent: Boolean = true,
    @SerialName("last_synced_at") val lastSyncedAt: String? = null,
) {
    /**
     * False for what RomM makes up for the device that asks when it never had the save from [updatedAt]: a sync at
     * that very time that isn't current.
     */
    fun hadSave(updatedAt: String): Boolean =
        isCurrent || (lastSyncedAt != null && RommTime.epochMs(lastSyncedAt) != RommTime.epochMs(updatedAt))
}

@Serializable
internal data class StateDto(
    val id: Int,
    @SerialName("file_name") val fileName: String,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("rom_id") val romId: Int,
    @SerialName("content_hash") val contentHash: String? = null,
    val emulator: String? = null,
    @SerialName("origin_device_id") val originDeviceId: String? = null,
    val core: String? = null,
    @SerialName("file_size_bytes") val sizeBytes: Long? = null,
) {
    fun toState() = RommState(id, fileName, updatedAt, romId, contentHash, emulator, originDeviceId, core, sizeBytes)
}

@Serializable
internal data class UploadStartDto(
    @SerialName("rom_id") val romId: Int?,
    val filename: String,
)

@Serializable
internal data class UploadStartedDto(
    @SerialName("upload_id") val uploadId: String,
)

@Serializable
internal data class ScanDto(
    val type: String,
    val platforms: List<Int>,
)

/** A save or state in a list read only for which games have one. */
@Serializable
internal data class SavedRomDto(
    @SerialName("rom_id") val romId: Int,
)
