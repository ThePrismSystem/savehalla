package io.github.theprismsystem.savehalla.core.romm

import io.github.theprismsystem.savehalla.core.backup.SaveUploader
import io.github.theprismsystem.savehalla.core.match.CatalogSource
import io.github.theprismsystem.savehalla.core.signin.DeviceAuth
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

/** The RomM 5.5 API calls SaveHalla makes. Every call throws [RommException] when it fails. */
class RommClient(
    baseUrl: HttpUrl,
    token: () -> String?,
    http: OkHttpClient,
) : DeviceAuth,
    CatalogSource,
    SaveUploader {
    private val api = RommHttp(baseUrl, token, http)

    /** The calls two-way sync makes. */
    val sync = RommSaveSync(api)

    /** The calls that send RomM a game it lacks. */
    val games = RommGames(api)

    suspend fun heartbeat(): Heartbeat =
        Heartbeat(api.get(api.url("api/heartbeat").build(), HeartbeatDto.serializer()).system.version)

    override suspend fun startDeviceSignIn(
        identifier: String,
        name: String,
        clientVersion: String,
        scopes: List<String>,
    ): DeviceCode {
        val request = DeviceInitDto(identifier, name, CLIENT, PLATFORM, clientVersion, scopes)
        val body = json(RommHttp.JSON.encodeToString(DeviceInitDto.serializer(), request))
        val code = api.post(api.url("api/auth/device/init").build(), body, DeviceCodeDto.serializer())
        return DeviceCode(
            code.deviceCode,
            code.userCode,
            code.verificationPath,
            code.verificationPathComplete,
            code.expiresIn,
            code.interval,
        )
    }

    override suspend fun pollDeviceToken(deviceCode: String): TokenPoll {
        val body =
            json(
                RommHttp.JSON.encodeToString(DeviceTokenRequestDto.serializer(), DeviceTokenRequestDto(deviceCode)),
            )
        val answer = api.send(api.url("api/auth/device/token").build()) { post(body) }
        if (answer.code == RommHttp.BAD_REQUEST) {
            val detail = api.detailOf(answer.body)
            return POLL_DETAILS[detail] ?: throw RommException.Http(answer.code, detail)
        }
        val granted = api.decode(api.check(answer), DeviceTokenDto.serializer())
        return TokenPoll.Granted(granted.accessToken, granted.deviceId, granted.expiresAt, granted.scopes.toSet())
    }

    override suspend fun platforms(): List<RommPlatform> =
        api
            .get(api.url("api/platforms").build(), ListSerializer(PlatformDto.serializer()))
            .map { RommPlatform(it.id, it.slug, it.name) }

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
        val page = api.get(url, RomPageDto.serializer())
        return RomPage(page.items.map { it.toCatalogRom() }, page.total)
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
            api.post(url.build(), body, SaveDto.serializer()).toSave()
        } catch (e: RommException.Http) {
            // RomM took the upload but its answer didn't arrive readable: the newest save this device
            // made in the slot is it, and uploading again would only add a copy.
            if (!e.unreadableAnswer) throw e
            saves(upload.romId, upload.slot)
                .filter { it.originDeviceId == upload.deviceId }
                .maxWithOrNull(compareBy<RommSave> { it.updatedAt }.thenBy { it.id }) ?: throw e
        }
    }

    override suspend fun uploadState(upload: StateUpload): RommState {
        val url =
            api
                .url("api/states")
                .addQueryParameter("rom_id", upload.romId.toString())
                .addQueryParameter("emulator", upload.emulator)
                .addQueryParameter("emulator_version", upload.emulatorVersion)
                .addQueryParameter("device_id", upload.deviceId)
                .build()
        return api.post(url, multipart("stateFile", upload.fileName, upload.body), StateDto.serializer()).toState()
    }

    suspend fun saves(
        romId: Int,
        slot: String,
    ): List<RommSave> {
        val url =
            api
                .url("api/saves")
                .addQueryParameter("rom_id", romId.toString())
                .addQueryParameter("slot", slot)
                .build()
        return api.get(url, ListSerializer(SaveDto.serializer())).map { it.toSave() }
    }

    private fun json(text: String): RequestBody = text.toRequestBody(JSON_TYPE)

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

    companion object {
        /** What SaveHalla asks for at sign-in: reading the library and writing saves. */
        private const val CLIENT = "SaveHalla"
        private const val PLATFORM = "android"
        private val BINARY_TYPE = "application/octet-stream".toMediaType()
        private val JSON_TYPE = "application/json".toMediaType()
        private val POLL_DETAILS =
            mapOf(
                "authorization_pending" to TokenPoll.Pending,
                "slow_down" to TokenPoll.SlowDown,
                "access_denied" to TokenPoll.Denied,
                "expired_token" to TokenPoll.Expired,
            )
    }
}
