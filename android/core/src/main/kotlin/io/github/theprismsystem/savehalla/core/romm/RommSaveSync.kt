package io.github.theprismsystem.savehalla.core.romm

import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/** What two-way sync reads from RomM: the saves and states of many games at once, and their files. */
interface SaveSource {
    /** Asked for by [deviceId], so each save names the device it came from. */
    suspend fun saves(
        romIds: List<Int>,
        slot: String,
        deviceId: String,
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
        deviceId: String,
    ): List<RommSave> = listed(romIds, slot, deviceId).map { it.toSave() }

    internal suspend fun listed(
        romIds: List<Int>,
        slot: String,
        deviceId: String,
    ): List<SaveDto> =
        romIds.chunked(IDS_PER_REQUEST).flatMap { page ->
            // RomM hides other devices from a device's token. A save it lists for a device names
            // them all.
            val url = api.url("api/saves").addQueryParameter("slot", slot).addQueryParameter("device_id", deviceId)
            page.forEach { url.addQueryParameter("rom_ids", it.toString()) }
            api.get(url.build(), ListSerializer(SaveDto.serializer()))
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

    private companion object {
        const val IDS_PER_REQUEST = 100
    }
}
