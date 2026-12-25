package io.github.theprismsystem.savehalla.e2e

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64

/** The test RomM's API as its admin: answering a device code, and reading and writing saves and games. */
class RommAdmin(
    val server: String,
    user: String,
    password: String,
) {
    private val auth = "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray())

    fun approve(
        userCode: String,
        scopes: List<String>,
    ) {
        val body = JSONObject().put("user_code", userCode).put("approved_scopes", JSONArray(scopes))
        call("api/auth/device/approve", body.toString())
    }

    fun deny(userCode: String) {
        call("api/auth/device/deny", JSONObject().put("user_code", userCode).toString())
    }

    /** The game whose file is [fileName], or null when RomM has none. */
    fun rom(fileName: String): JSONObject? {
        val items = JSONObject(call("api/roms?limit=$ROMS_LISTED")).getJSONArray("items")
        return (0 until items.length()).map { items.getJSONObject(it) }.singleOrNull {
            it.getString("fs_name") == fileName
        }
    }

    fun romId(fileName: String): Int = checkNotNull(rom(fileName)) { "RomM has no $fileName" }.getInt("id")

    /** Revokes every token device [deviceId] signed in with, as a player removing its access in RomM would. */
    fun revokeTokens(deviceId: String) {
        val tokens = JSONArray(call("api/client-tokens"))
        (0 until tokens.length())
            .map { tokens.getJSONObject(it) }
            .filter { it.optString("device_id") == deviceId }
            .forEach { call("api/client-tokens/${it.getInt("id")}", null, "application/json", "DELETE") }
    }

    /** Takes game [romId] out of RomM and its library folder. */
    fun deleteRom(romId: Int) {
        val ids = JSONArray(listOf(romId))
        call("api/roms/delete", JSONObject().put("roms", ids).put("delete_from_fs", ids).toString())
    }

    fun saves(romId: Int): List<JSONObject> = list("api/saves?rom_id=$romId")

    /** Deletes every save and state of [romId], so each test starts from an empty RomM. */
    fun clear(romId: Int) {
        val saves = saves(romId).map { it.getInt("id") }
        if (saves.isNotEmpty()) call("api/saves/delete", JSONObject().put("saves", JSONArray(saves)).toString())
        val states = states(romId).map { it.getInt("id") }
        if (states.isNotEmpty()) call("api/states/delete", JSONObject().put("states", JSONArray(states)).toString())
    }

    /** Registers another device, as a second console of the same player would be. */
    fun registerDevice(name: String): String =
        JSONObject(call("api/devices", JSONObject().put("name", name).put("allow_existing", false).toString()))
            .getString("device_id")

    /** Uploads [bytes] as [deviceId]'s save of [romId] in [slot]; returns the save's ID. */
    fun uploadSave(
        romId: Int,
        slot: String,
        deviceId: String,
        file: Pair<String, ByteArray>,
        contentHash: String,
    ): Int {
        val query =
            "rom_id=$romId&emulator=$EMULATOR&slot=$slot&device_id=$deviceId" +
                "&content_hash=$contentHash&overwrite=true"
        return upload("api/saves?$query", "saveFile", file)
    }

    fun states(romId: Int): List<JSONObject> = list("api/states?rom_id=$romId")

    /** Uploads [file] as [deviceId]'s save state of [romId]; returns the state's ID. */
    fun uploadState(
        romId: Int,
        deviceId: String,
        file: Pair<String, ByteArray>,
    ): Int = upload("api/states?rom_id=$romId&emulator=$EMULATOR&device_id=$deviceId", "stateFile", file)

    /** The stored file of save [saveId]. */
    fun content(saveId: Int): ByteArray = download("api/saves/$saveId/content")

    /** The stored file of save state [stateId]. */
    fun stateContent(stateId: Int): ByteArray = download("api/states/$stateId/content")

    private fun upload(
        path: String,
        field: String,
        file: Pair<String, ByteArray>,
    ): Int {
        val boundary = "savehalla-${System.nanoTime()}"
        val head =
            "--$boundary\r\nContent-Disposition: form-data; name=\"$field\"; filename=\"${file.first}\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n"
        val bytes = head.toByteArray() + file.second + "\r\n--$boundary--\r\n".toByteArray()
        return JSONObject(call(path, bytes, "multipart/form-data; boundary=$boundary")).getInt("id")
    }

    private fun download(path: String): ByteArray {
        val connection = URI(server.trimEnd('/') + "/" + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("Authorization", auth)
            check(connection.responseCode in OK_CODES) { "$path answered ${connection.responseCode}" }
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    private fun list(path: String): List<JSONObject> {
        val array = JSONArray(call(path))
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    private fun call(
        path: String,
        body: String? = null,
    ): String = call(path, body?.toByteArray(), "application/json")

    private fun call(
        path: String,
        body: ByteArray?,
        type: String,
        method: String? = null,
    ): String {
        val connection = URI(server.trimEnd('/') + "/" + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("Authorization", auth)
            method?.let { connection.requestMethod = it }
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", type)
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            check(code in OK_CODES) { "$path answered $code" }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        val OK_CODES = 200..299
        const val ROMS_LISTED = 100
        const val EMULATOR = "dolphin_standalone"
    }
}
