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

    fun states(romId: Int): List<JSONObject> = list("api/states?rom_id=$romId")

    private fun list(path: String): List<JSONObject> {
        val array = JSONArray(call(path))
        return (0 until array.length()).map { array.getJSONObject(it) }
    }

    private fun call(
        path: String,
        body: String? = null,
    ): String {
        val connection = URI(server.trimEnd('/') + "/" + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("Authorization", auth)
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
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
