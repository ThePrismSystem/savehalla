package io.github.theprismsystem.savehalla.core.romm

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Runs against the RomM 5.5.2 that scripts/romm-test-server.sh starts (scripts/check-android.sh integration). */
class RommIntegrationTest {
    private val url: HttpUrl = env("ROMM_TEST_URL").toHttpUrl()
    private val admin = Credentials.basic(env("ROMM_TEST_USER"), env("ROMM_TEST_PASSWORD"))
    private val http = OkHttpClient()
    private val anonymous = RommClient(url, { null }, http)
    private val dir: File = Files.createTempDirectory("itest").toFile()
    private val unique = UUID.randomUUID().toString().take(8)

    private class Device(
        val client: RommClient,
        val token: String,
        val id: String,
    )

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun heartbeatIs552() =
        runBlocking {
            assertEquals("5.5.2", anonymous.heartbeat().version)
        }

    @Test
    fun deviceSignInGrantsTokenAfterApproval() =
        runBlocking {
            val device = signIn("itest-$unique")
            assertTrue(device.id.isNotBlank())
            assertTrue(device.client.platforms().isNotEmpty())
        }

    @Test
    fun pendingSignInIsPending() =
        runBlocking {
            val code = anonymous.startDeviceSignIn("pending-$unique", "pending-$unique", VERSION, RommClient.SCOPES)
            assertEquals(TokenPoll.Pending, anonymous.pollDeviceToken(code.deviceCode))
        }

    @Test
    fun deniedSignInIsDenied() =
        runBlocking {
            val code = anonymous.startDeviceSignIn("denied-$unique", "denied-$unique", VERSION, RommClient.SCOPES)
            adminPost("api/auth/device/deny", buildJsonObject { put("user_code", code.userCode) }.toString())
            assertEquals(TokenPoll.Denied, anonymous.pollDeviceToken(code.deviceCode))
        }

    @Test
    fun platformsAndRomsListTheTestGames() =
        runBlocking {
            val client = shared(0).client
            val platforms = client.platforms().associateBy { it.slug }
            val disc = client.roms(requireNotNull(platforms["ngc"]).id, 0, PAGE).items.single()
            assertEquals("SaveHalla Disc (USA).iso", disc.fsName)
            assertEquals("47534845", disc.titleId)
            assertTrue(disc.hashes.isNotEmpty())
            val cartridge = client.roms(requireNotNull(platforms["gba"]).id, 0, PAGE).items.single()
            assertEquals("SaveHalla Test (USA).gba", cartridge.fsName)
        }

    @Test
    fun listsEveryVersionInASlot() =
        runBlocking {
            val device = shared(0)
            val rom = disc(device.client)
            val slot = "versions-$unique"
            repeat(3) { version -> device.client.uploadSave(save(rom, device, slot, "version $version", keep = null)) }
            assertEquals(
                3,
                device.client.sync
                    .saves(listOf(rom), slot)
                    .size,
            )
        }

    @Test
    fun uploadSaveKeepsOnlyTheLimit() =
        runBlocking {
            val device = shared(0)
            val rom = disc(device.client)
            val slot = "keep-$unique"
            repeat(3) { version -> device.client.uploadSave(save(rom, device, slot, "version $version", keep = 2)) }
            assertEquals(2, device.client.saves(rom, slot).size)
        }

    @Test
    fun secondDeviceSlotIsSeparate() =
        runBlocking {
            val first = shared(0)
            val second = shared(1)
            val rom = disc(first.client)
            first.client.uploadSave(save(rom, first, "first-$unique", "from the first", keep = 5))
            second.client.uploadSave(save(rom, second, "second-$unique", "from the second", keep = 5))
            assertEquals(listOf("first-$unique"), first.client.saves(rom, "first-$unique").map { it.slot })
            assertEquals(listOf("second-$unique"), first.client.saves(rom, "second-$unique").map { it.slot })
        }

    @Test
    fun uploadStateTwiceKeepsOneState() =
        runBlocking {
            val device = shared(0)
            val rom = disc(device.client)
            val name = "GSHE01-$unique.s01"
            val first = File(dir, "first").also { it.writeText("short") }
            val second = File(dir, "second").also { it.writeText("a longer state than before") }
            device.client.uploadState(StateUpload(rom, "dolphin_standalone", "2512", device.id, name, first))
            device.client.uploadState(StateUpload(rom, "dolphin_standalone", "2512", device.id, name, second))
            val states = statesNamed(device, rom, name)
            assertEquals(listOf(second.length()), states)
        }

    @Test
    fun savedOnOneDeviceDownloadsOnAnother() =
        runBlocking {
            val first = shared(0)
            val second = shared(1)
            val rom = disc(first.client)
            val slot = "shared-$unique"
            first.client.uploadSave(save(rom, first, slot, "from the first", keep = 5))
            val listed =
                second.client.sync
                    .saves(listOf(rom), slot)
                    .single()
            assertEquals(rom, listed.romId)
            assertEquals("dolphin_standalone", listed.emulator)
            assertEquals(first.id, listed.originDeviceId)
            val into = File(dir, "pulled")
            second.client.sync.downloadSave(listed.id, second.id, into)
            assertEquals("from the first", into.readText())
        }

    @Test
    fun uploadOverProgressNotSeenIs409() =
        runBlocking {
            val first = shared(0)
            val second = shared(1)
            val rom = disc(first.client)
            val slot = "contested-$unique"
            first.client.uploadSave(save(rom, first, slot, "first progress", keep = 5))
            val behind = save(rom, second, slot, "other progress", keep = 5)
            assertFailsWith<RommException.Conflict> { second.client.uploadSave(behind) }
            second.client.uploadSave(behind.copy(overwrite = true))
            assertEquals(
                2,
                second.client.sync
                    .saves(listOf(rom), slot)
                    .size,
            )
        }

    @Test
    fun downloadThenUploadIsAccepted() =
        runBlocking {
            val first = shared(0)
            val second = shared(1)
            val rom = disc(first.client)
            val slot = "relay-$unique"
            first.client.uploadSave(save(rom, first, slot, "first progress", keep = 5))
            val head =
                second.client.sync
                    .saves(listOf(rom), slot)
                    .single()
            second.client.sync.downloadSave(head.id, second.id, File(dir, "pulled"))
            second.client.uploadSave(save(rom, second, slot, "more progress", keep = 5))
            assertEquals(
                2,
                second.client.sync
                    .saves(listOf(rom), slot)
                    .size,
            )
        }

    @Test
    fun stateListsWithItsHashAndDownloads() =
        runBlocking {
            val device = shared(0)
            val rom = disc(device.client)
            val name = "GSHE01-$unique.s02"
            val body = File(dir, "state").also { it.writeText("state for $unique") }
            device.client.uploadState(StateUpload(rom, "dolphin_standalone", "2512", device.id, name, body))
            val listed =
                device.client.sync
                    .states(listOf(rom))
                    .single { it.fileName == name }
            assertEquals("dolphin_standalone", listed.emulator)
            assertEquals(device.id, listed.originDeviceId)
            assertTrue(!listed.contentHash.isNullOrBlank())
            val into = File(dir, "pulled-state")
            device.client.sync.downloadState(listed.id, into)
            assertEquals("state for $unique", into.readText())
        }

    @Test
    fun badTokenIsUnauthorized() =
        runBlocking {
            assertFailsWith<RommException.Unauthorized> { RommClient(url, { "rmm_not_a_token" }, http).platforms() }
            Unit
        }

    /** Devices the save and state tests share, signed in once per run: RomM allows 10 sign-ins a minute. */
    private suspend fun shared(index: Int): Device {
        while (sharedDevices.size <= index) sharedDevices += signIn("shared-${sharedDevices.size}-$unique")
        return sharedDevices[index]
    }

    private suspend fun signIn(name: String): Device {
        val code = anonymous.startDeviceSignIn(name, name, VERSION, RommClient.SCOPES)
        val approval =
            buildJsonObject {
                put("user_code", code.userCode)
                putJsonArray(
                    "approved_scopes",
                ) { RommClient.SCOPES.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
            }
        adminPost("api/auth/device/approve", approval.toString())
        repeat(POLLS) {
            when (val poll = anonymous.pollDeviceToken(code.deviceCode)) {
                is TokenPoll.Granted -> return Device(RommClient(url, { poll.token }, http), poll.token, poll.deviceId)
                TokenPoll.Pending, TokenPoll.SlowDown -> delay(code.interval * MS_PER_SECOND)
                else -> error("Sign-in ended with $poll")
            }
        }
        error("Sign-in wasn't granted after $POLLS polls")
    }

    private suspend fun disc(client: RommClient): Int {
        val ngc = client.platforms().single { it.slug == "ngc" }
        return client
            .roms(ngc.id, 0, PAGE)
            .items
            .single()
            .id
    }

    private fun save(
        rom: Int,
        device: Device,
        slot: String,
        text: String,
        keep: Int?,
    ): SaveUpload {
        val file = File(dir, "save-${UUID.randomUUID()}").also { it.writeText(text) }
        return SaveUpload(
            rom,
            "dolphin_standalone",
            "2512",
            slot,
            device.id,
            sha256(text),
            keep,
            "SaveHalla Disc.zip",
            file,
        )
    }

    /** The sizes of the ROM's states called [name]; the client itself never lists states. */
    private fun statesNamed(
        device: Device,
        rom: Int,
        name: String,
    ): List<Long> {
        val request =
            Request
                .Builder()
                .url(
                    url
                        .newBuilder()
                        .addPathSegments("api/states")
                        .addQueryParameter("rom_id", rom.toString())
                        .build(),
                ).header("Authorization", "Bearer ${device.token}")
                .build()
        val body = http.newCall(request).execute().use { requireNotNull(it.body).string() }
        return Json
            .parseToJsonElement(body)
            .jsonArray
            .map { it.jsonObject }
            .filter { it.getValue("file_name").jsonPrimitive.content == name }
            .map {
                it
                    .getValue("file_size_bytes")
                    .jsonPrimitive.int
                    .toLong()
            }
    }

    private fun adminPost(
        path: String,
        json: String,
    ) {
        val request =
            Request
                .Builder()
                .url(url.newBuilder().addPathSegments(path).build())
                .header("Authorization", admin)
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()
        http.newCall(request).execute().use { check(it.isSuccessful) { "$path answered ${it.code}" } }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val VERSION = "0.0.0-itest"
        const val PAGE = 50
        const val POLLS = 10
        const val MS_PER_SECOND = 1_000L
        private val sharedDevices = mutableListOf<Device>()

        fun env(name: String): String =
            requireNotNull(System.getenv(name)) { "$name isn't set; run scripts/check-android.sh integration" }
    }
}
