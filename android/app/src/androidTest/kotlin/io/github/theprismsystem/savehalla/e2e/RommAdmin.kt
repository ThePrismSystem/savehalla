package io.github.theprismsystem.savehalla.e2e

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.util.Base64

/** The test RomM's API as its admin: approving a device code and reading what was uploaded. */
class RommAdmin(
    private val server: String,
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

    /** The ID of the game whose file is [fileName]. */
    fun romId(fileName: String): Int {
        val items = JSONObject(call("api/roms?limit=50")).getJSONArray("items")
        return (0 until items.length())
            .map {
                items.getJSONObject(it)
            }.single { it.getString("fs_name") == fileName }
            .getInt("id")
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
            "rom_id=$romId&emulator=dolphin_standalone&slot=$slot&device_id=$deviceId" +
                "&content_hash=$contentHash&overwrite=true"
        val boundary = "savehalla-${System.nanoTime()}"
        val body =
            "--$boundary\r\nContent-Disposition: form-data; name=\"saveFile\"; filename=\"${file.first}\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n"
        val bytes = body.toByteArray() + file.second + "\r\n--$boundary--\r\n".toByteArray()
        return JSONObject(call("api/saves?$query", bytes, "multipart/form-data; boundary=$boundary")).getInt("id")
    }

    fun states(romId: Int): List<JSONObject> = list("api/states?rom_id=$romId")

    /** The stored file of save [saveId]. */
    fun content(saveId: Int): ByteArray {
        val connection =
            URI(
                server.trimEnd('/') + "/api/saves/$saveId/content",
            ).toURL().openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("Authorization", auth)
            check(connection.responseCode in OK_CODES) { "save $saveId answered ${connection.responseCode}" }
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
    ): String {
        val connection = URI(server.trimEnd('/') + "/" + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("Authorization", auth)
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
    }
}
