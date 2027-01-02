package io.github.theprismsystem.savehalla.core.romm

import io.github.theprismsystem.savehalla.core.backup.SaveUploader
import io.github.theprismsystem.savehalla.core.match.CatalogSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.signin.DeviceAuth
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.HttpUrl
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.net.SocketTimeoutException

/** The RomM 5.5 API calls SaveHalla makes. Every call throws [RommException] when it fails. */
class RommClient(
    baseUrl: HttpUrl,
    token: () -> String?,
    http: OkHttpClient,
) : DeviceAuth,
    CatalogSource,
    SaveUploader {
    private val api = RommHttp(baseUrl, token, http)
    private val search = ServerSearch(baseUrl, http)

    /** The calls two-way sync makes. */
    val sync = RommSaveSync(api)

    /** The calls that send RomM a game it lacks. */
    val games = RommGames(api)

    /** Whether RomM is at this address, and where a redirect says it is. Sends no token. */
    suspend fun heartbeat(): Heartbeat {
        val (address, answer) = search.find(HEARTBEAT)
        return Heartbeat(api.decode(api.check(answer), HeartbeatDto.serializer()).system.version, address)
    }

    override suspend fun startDeviceSignIn(
        identifier: String,
        name: String,
        clientVersion: String,
        scopes: List<String>,
    ): DeviceCode {
        val request = DeviceInitDto(identifier, name, CLIENT, PLATFORM, clientVersion, scopes)
        val body = jsonBody(DeviceInitDto.serializer(), request)
        val code = api.post(api.url("api/auth/device/init").build(), body, DeviceCodeDto.serializer())
        return DeviceCode(
            code.deviceCode,
            code.userCode,
            code.verificationPathComplete,
            code.expiresIn,
            code.interval,
        )
    }

    override suspend fun pollDeviceToken(deviceCode: String): TokenPoll {
        val body = jsonBody(DeviceTokenRequestDto.serializer(), DeviceTokenRequestDto(deviceCode))
        val answer = api.send(api.url("api/auth/device/token").build()) { post(body) }
        if (answer.code == RommHttp.BAD_REQUEST) {
            val detail = api.detailOf(answer.body)
            return POLL_DETAILS[detail] ?: throw RommException.Http(answer.code, detail)
        }
        val granted = api.decode(api.check(answer), DeviceTokenDto.serializer())
        return TokenPoll.Granted(granted.accessToken, granted.deviceId, granted.expiresAt, granted.scopes.toSet())
    }

    override suspend fun platforms(): List<RommPlatform> = api.platforms()

    override suspend fun roms(
        platformId: Int,
        offset: Int,
        limit: Int,
    ): RomPage {
        val url =
            api
                .url("api/roms")
                .addQueryParameter("platform_ids", platformId.toString())
                .addQueryParameter("with_files", "true")
                .addQueryParameter("offset", offset.toString())
                .addQueryParameter("limit", limit.toString())
                .build()
        val page = api.get(url, RomPageDto.serializer(), slow = true)
        return RomPage(page.items.map { it.toCatalogRom() }, page.total)
    }

    override suspend fun rom(id: Int): CatalogRom? =
        try {
            api.get(api.url("api/roms/$id").build(), RomDto.serializer(), slow = true).toCatalogRom()
        } catch (e: RommException.Http) {
            if (e.code == RommHttp.NOT_FOUND) null else throw e
        }

    override suspend fun savedRoms(states: Boolean): Set<Int> {
        val saves = api.url("api/saves").addQueryParameter("slot", Settings.SHARED_SLOT).build()
        return listOfNotNull(saves, api.url("api/states").build().takeIf { states })
            .flatMap { api.get(it, ListSerializer(SavedRomDto.serializer()), slow = true) }
            .map { it.romId }
            .toSet()
    }

    override suspend fun uploadSave(upload: SaveUpload): RommSave {
        val url =
            api
                .url("api/saves")
                .addQueryParameter("rom_id", upload.romId.toString())
                .addQueryParameter("emulator", upload.emulator)
                .addQueryParameter("emulator_version", upload.emulatorVersion)
                .addQueryParameter("slot", upload.slot)
                .addQueryParameter("device_id", upload.deviceId)
                .addQueryParameter("content_hash", upload.contentHash)
                .addQueryParameter("autocleanup", (upload.keep != null).toString())
                .addQueryParameter("overwrite", upload.overwrite.toString())
        upload.keep?.let { url.addQueryParameter("autocleanup_limit", it.toString()) }
        val body = multipart("saveFile", upload.fileName, upload.body)
        return try {
            api.label(api.post(url.build(), body, SaveDto.serializer(), slow = true), upload)
        } catch (e: RommException) {
            // RomM may have taken the upload though its answer didn't arrive in time or readable. If the
            // slot's newest save is from this device and has the same contents, uploading again would
            // only add a copy. An older save with these contents does not count: another one is above it.
            if (!e.mayHaveWorked) throw e
            stored(upload) ?: throw e
        }
    }

    override suspend fun stored(upload: SaveUpload): RommSave? =
        sync
            .listed(listOf(upload.romId), upload.slot, upload.deviceId)
            .maxWithOrNull(compareBy(NEWEST_LAST) { it.toSave() })
            ?.takeIf {
                it.originDeviceId == upload.deviceId && it.contentHash.equals(upload.contentHash, ignoreCase = true)
            }?.let { api.label(it, upload) }

    override suspend fun uploadState(upload: StateUpload): RommState {
        val url =
            api
                .url("api/states")
                .addQueryParameter("rom_id", upload.romId.toString())
                .addQueryParameter("emulator", upload.emulator)
                .addQueryParameter("emulator_version", upload.emulatorVersion)
                .addQueryParameter("device_id", upload.deviceId)
        upload.maker?.let { url.addQueryParameter("core", it) }
        return api
            .post(url.build(), multipart("stateFile", upload.fileName, upload.body), StateDto.serializer(), slow = true)
            .toState()
    }

    companion object {
        const val HEARTBEAT = "api/heartbeat"

        /** The client name RomM shows for this device. */
        private const val CLIENT = "SaveHalla"
        private const val PLATFORM = "android"
        private val POLL_DETAILS =
            mapOf(
                "authorization_pending" to TokenPoll.Pending,
                "slow_down" to TokenPoll.SlowDown,
                "access_denied" to TokenPoll.Denied,
                "expired_token" to TokenPoll.Expired,
            )
    }
}

private fun multipart(
    field: String,
    fileName: String,
    file: File,
): MultipartBody =
    MultipartBody
        .Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart(field, fileName, file.asRequestBody(BINARY_TYPE))
        .build()

/** Whether RomM may have done what was asked, though no answer that says so arrived. */
internal val RommException.mayHaveWorked: Boolean
    get() = (this is RommException.Http && unreadableAnswer) || cause is SocketTimeoutException

/**
 * Puts on [save] what [upload] says of it, beside the labels the player gave it. RomM has the save already, so a
 * failure here only leaves it with the date of its upload.
 */
private suspend fun RommHttp.label(
    save: SaveDto,
    upload: SaveUpload,
): RommSave {
    val before = save.labels.orEmpty()
    val madeFrom = upload.madeFrom?.takeIf { save.id > it.newest && before.none(MadeFrom::isLabel) }
    val ours = listOfNotNull(upload.played?.label, madeFrom?.label)
    if (ours.isEmpty()) return save.toSave()
    val labels = before.filterNot(Played::isLabel) + ours
    val body = jsonBody(LabelsDto.serializer(), LabelsDto(labels))
    return try {
        check(send(url("api/saves/${save.id}/labels").build()) { put(body) })
        save.copy(labels = labels).toSave()
    } catch (_: RommException) {
        save.toSave()
    }
}
