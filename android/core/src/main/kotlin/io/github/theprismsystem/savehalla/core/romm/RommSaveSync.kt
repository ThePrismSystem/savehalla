package io.github.theprismsystem.savehalla.core.romm

import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/** What two-way sync reads from RomM: the saves and states of many games at once, and their files. */
interface SaveSource {
    suspend fun saves(
        romIds: List<Int>,
        slot: String,
    ): List<RommSave>

    suspend fun states(romIds: List<Int>): List<RommState>

    suspend fun downloadSave(
        id: Int,
        deviceId: String,
        into: File,
    )

    suspend fun downloadState(
        id: Int,
        into: File,
    )
}

class RommSaveSync internal constructor(
    private val api: RommHttp,
) : SaveSource {
    /** Every save of [romIds] in [slot], asking for at most 100 games at a time. */
    override suspend fun saves(
        romIds: List<Int>,
        slot: String,
    ): List<RommSave> =
        romIds.chunked(IDS_PER_REQUEST).flatMap { page ->
            val url = api.url("api/saves").addQueryParameter("slot", slot)
            page.forEach { url.addQueryParameter("rom_ids", it.toString()) }
            api.get(url.build(), ListSerializer(SaveDto.serializer())).map { it.toSave() }
        }

    /** Every state of [romIds], asking for at most 100 games at a time. */
    override suspend fun states(romIds: List<Int>): List<RommState> =
        romIds.chunked(IDS_PER_REQUEST).flatMap { page ->
            val url = api.url("api/states")
            page.forEach { url.addQueryParameter("rom_ids", it.toString()) }
            api.get(url.build(), ListSerializer(StateDto.serializer())).map { it.toState() }
        }

    /**
     * Downloads the save as it was uploaded, the unit sigil restores, into [into]. RomM records
     * that [deviceId] holds it, so the next upload from this device isn't refused.
     */
    override suspend fun downloadSave(
        id: Int,
        deviceId: String,
        into: File,
    ) {
        api.download(api.url("api/saves/$id/content").addQueryParameter("device_id", deviceId).build(), into)
    }

    override suspend fun downloadState(
        id: Int,
        into: File,
    ) {
        api.download(api.url("api/states/$id/content").build(), into)
    }

    /** The name the device [id] was signed in with, if it gave one. */
    suspend fun deviceName(id: String): String? =
        api.get(api.url("api/devices").addPathSegment(id).build(), DeviceDto.serializer()).name

    private companion object {
        const val IDS_PER_REQUEST = 100
    }
}
