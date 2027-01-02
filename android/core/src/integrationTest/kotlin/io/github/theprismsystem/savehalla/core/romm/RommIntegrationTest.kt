package io.github.theprismsystem.savehalla.core.romm

import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.signin.SignInScopes
import io.github.theprismsystem.savehalla.core.sync.Versions
import io.github.theprismsystem.savehalla.core.upload.GameUpload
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
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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
        val name: String,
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
            val code =
                anonymous.startDeviceSignIn(
                    "pending-$unique",
                    "pending-$unique",
                    VERSION,
                    SignInScopes.of(uploadGames = false),
                )
            assertEquals(TokenPoll.Pending, anonymous.pollDeviceToken(code.deviceCode))
        }

    @Test
    fun deniedSignInIsDenied() =
        runBlocking {
            val code =
                anonymous.startDeviceSignIn(
                    "denied-$unique",
                    "denied-$unique",
                    VERSION,
                    SignInScopes.of(uploadGames = false),
                )
            adminPost("api/auth/device/deny", buildJsonObject { put("user_code", code.userCode) }.toString())
            assertEquals(TokenPoll.Denied, anonymous.pollDeviceToken(code.deviceCode))
        }

    @Test
    fun platformsAndRomsListTheTestGames() =
        runBlocking {
            val client = shared(0).client
            val platforms = client.platforms().associateBy { it.slug }
            val disc = client.roms(requireNotNull(platforms["ngc"]).id, 0, PAGE).items.single { it.fsName == DISC }
            assertEquals("47534845", disc.titleId)
            for (platform in platforms.values.filter { it.slug in setOf("ngc", "gba") }) {
                assertEquals(client.roms(platform.id, 0, PAGE).total, platform.romCount)
            }
            val cartridge =
                client.roms(requireNotNull(platforms["gba"]).id, 0, PAGE).items.single {
                    it.fsName ==
                        CARTRIDGE
                }
            // Matching by hash finds a game only when RomM's hashes are in FileHasher's form.
            for ((rom, file) in listOf(
                // The library the server scans: romm-test-server.sh adds the disc to a copy of test/romm/library.
                disc to File(env("ROMM_TEST_LIBRARY"), "roms/ngc/$DISC"),
                cartridge to File(env("ROMM_TEST_LIBRARY"), "roms/gba/$CARTRIDGE"),
            )) {
                val ours = FileHasher.hash(file)
                assertTrue(rom.hashes.containsAll(listOf(ours.md5, ours.sha1)), "${rom.hashes} lacks $ours")
            }
        }

    @Test
    fun listsEveryVersionInASlot() =
        runBlocking {
            val device = shared(0)
            val rom = disc(device.client)
            val slot = "versions-$unique"
            val ids =
                (0 until 3).map {
                    device.client
                        .uploadSave(
                            save(rom, device, slot, "version $it", keep = null),
                        ).id
                }
            val listed = Versions.list(device.client.sync, rom, listOf(slot), device.id, null)
            assertEquals(ids.reversed(), listed.map { it.id })
            // The newest-first order rests on reading RomM's own time format.
            assertTrue(listed.all { RommTime.epochMs(it.updatedAt) != null }, listed.map { it.updatedAt }.toString())
        }

    @Test
    fun uploadSaveKeepsOnlyTheLimit() =
        runBlocking {
            val device = shared(0)
            val rom = disc(device.client)
            val slot = "keep-$unique"
            val ids = (0 until 3).map { device.client.uploadSave(save(rom, device, slot, "version $it", keep = 2)).id }
            // The two RomM keeps are the newest.
            assertEquals(
                ids.takeLast(2).toSet(),
                device.client.sync
                    .saves(listOf(rom), slot, device.id)
                    .map { it.id }
                    .toSet(),
            )
        }

    @Test
    fun aSaveSaysWhenItWasPlayed() =
        runBlocking {
            val device = shared(0)
            val rom = disc(device.client)
            val slot = "played-$unique"
            val played = Played(1_798_736_700_000, "Dolphin")
            val sent = device.client.uploadSave(save(rom, device, slot, "played", keep = 2).copy(played = played))
            assertEquals(played, sent.played)
            val listed =
                device.client.sync
                    .saves(listOf(rom), slot, device.id)
                    .single()
            // The label leaves the save's own time alone, which two-way sync compares.
            assertEquals(played to sent.updatedAt, listed.played to listed.updatedAt)
        }

    @Test
    fun secondDeviceSlotIsSeparate() =
        runBlocking {
            val first = shared(0)
            val second = shared(1)
            val rom = disc(first.client)
            first.client.uploadSave(save(rom, first, "first-$unique", "from the first", keep = 5))
            second.client.uploadSave(save(rom, second, "second-$unique", "from the second", keep = 5))
            for (slot in listOf("first-$unique", "second-$unique")) {
                assertEquals(
                    listOf(slot),
                    first.client.sync
                        .saves(listOf(rom), slot, first.id)
                        .map { it.slot },
                )
            }
        }

    @Test
    fun savedRomsNamesGamesWithASharedSaveOrAState() =
        runBlocking {
            val client = shared(0).client
            val device = shared(0)
            val rom = disc(client)
            // Every run shares this slot, so another device's save may be in it.
            val upload = save(rom, device, Settings.SHARED_SLOT, "saved for $unique", keep = 5)
            client.uploadSave(upload.copy(overwrite = true))
            assertTrue(rom in client.savedRoms())
            val platform = client.platforms().single { it.slug == "ngc" }
            val listed = client.roms(platform.id, 0, PAGE).items.single { it.id == rom }
            val sizes = listed.sizes
            assertTrue(sizes.isNotEmpty() && sizes.all { it > 0 }, "$sizes")
            val alone = assertNotNull(client.rom(rom))
            val named = { game: CatalogRom -> Triple(game.fsName, game.platformSlug, game.titleId) }
            assertEquals(named(listed), named(alone))
            assertNull(client.rom(NO_GAME))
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
            val upload = save(rom, first, slot, "from the first", keep = 5)
            first.client.uploadSave(upload)
            val listed =
                second.client.sync
                    .saves(listOf(rom), slot, second.id)
                    .single()
            assertEquals(rom, listed.romId)
            assertEquals("dolphin_standalone", listed.emulator)
            assertEquals(first.id, listed.originDeviceId)
            // RomM lists its own hash of the file, which sigil's content hash is made to equal.
            // Two-way sync compares the two to tell whether RomM's save is newer.
            assertEquals(upload.contentHash, listed.contentHash)
            // The name another device's save shows, which RomM gives only in the save's syncs.
            assertEquals(first.name, listed.originDeviceName)
            val into = File(dir, "pulled")
            second.client.sync.downloadSave(listed.id, second.id, into)
            assertEquals("from the first", into.readText())
            // The size a download is checked against before it's restored.
            assertEquals(into.length(), listed.sizeBytes)
        }

    @Test
    fun saveListTakesSeveralGames() =
        runBlocking {
            val device = shared(0)
            val gba = device.client.platforms().single { it.slug == "gba" }
            val cartridge =
                device.client
                    .roms(gba.id, 0, PAGE)
                    .items
                    .single { it.fsName == CARTRIDGE }
                    .id
            val disc = disc(device.client)
            val slot = "both-$unique"
            device.client.uploadSave(save(disc, device, slot, "disc", keep = 5))
            device.client.uploadSave(save(cartridge, device, slot, "cartridge", keep = 5))
            assertEquals(
                setOf(disc, cartridge),
                device.client.sync
                    .saves(listOf(disc, cartridge), slot, device.id)
                    .map { it.romId }
                    .toSet(),
            )
            assertEquals(
                listOf(disc),
                device.client.sync
                    .saves(listOf(disc), slot, device.id)
                    .map { it.romId },
            )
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
                    .saves(listOf(rom), slot, second.id)
                    .size,
            )
        }

    /** Why an upload looks at the slot first: RomM goes by content alone, and moves the old row above newer saves. */
    @Test
    fun theSameContentFromAnotherEmulatorMovesTheOldRowUp() =
        runBlocking {
            val device = shared(0)
            val rom = disc(device.client)
            val slot = "twice-$unique"
            val old = save(rom, device, slot, "hour 10 $unique", keep = 5)
            val first = device.client.uploadSave(old)
            val second = device.client.uploadSave(save(rom, device, slot, "hour 50 $unique", keep = 5))
            val rows =
                suspend {
                    device.client.sync
                        .saves(listOf(rom), slot, device.id)
                        .sortedWith(compareBy({ it.updatedAt }, { it.id }))
                }

            val other = old.copy(emulator = "retroarch_dolphin")
            val answer = device.client.uploadSave(other)
            assertEquals(first.id to "dolphin_standalone", answer.id to answer.emulator)
            val moved = rows()
            assertEquals(listOf(second.id, first.id), moved.map { it.id })

            // With overwrite it gets a row of its own, and the others stay as they are. RomM gives a row that it moves
            // up a time of up to a second ahead, so the new row needn't be the last.
            val own = device.client.uploadSave(other.copy(overwrite = true, isShared = true))
            val (ours, others) = rows().partition { it.id == own.id }
            assertEquals(moved.map { it.id to it.updatedAt }, others.map { it.id to it.updatedAt })
            val listed = ours.single()
            assertEquals("retroarch_dolphin" to true, listed.emulator to listed.isShared)
        }

    @Test
    fun aListTellsWhichDevicesHadASave() =
        runBlocking {
            val first = shared(0)
            val second = shared(1)
            val rom = disc(first.client)
            val slot = "had-$unique"
            val sent = first.client.uploadSave(save(rom, first, slot, "progress $unique", keep = 5))
            val had = { asks: Device ->
                suspend {
                    asks.client.sync
                        .saves(listOf(rom), slot, asks.id)
                        .single()
                        .syncedBy
                }
            }
            assertEquals(setOf(first.id), had(second)())
            second.client.sync.downloadSave(sent.id, second.id, File(dir, "had"))
            // Not before the device says that the save is in place.
            assertEquals(setOf(first.id), had(second)())
            second.client.sync.noteHad(sent.id, second.id)
            assertEquals(setOf(first.id, second.id), had(second)())
            assertEquals(setOf(first.id, second.id), had(first)())
        }

    @Test
    fun aDeviceCanSayThatItHadASave() =
        runBlocking {
            val first = shared(0)
            val second = shared(1)
            val rom = disc(first.client)
            val slot = "noted-$unique"
            val sent = first.client.uploadSave(save(rom, first, slot, "the same $unique", keep = 5))
            second.client.sync.noteHad(sent.id, second.id)
            val listed =
                second.client.sync
                    .saves(listOf(rom), slot, second.id)
                    .single()
            assertEquals(setOf(first.id, second.id) to sent.updatedAt, listed.syncedBy to listed.updatedAt)
            // So the next upload isn't refused.
            second.client.uploadSave(save(rom, second, slot, "more $unique", keep = 5))
            Unit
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
                    .saves(listOf(rom), slot, second.id)
                    .single()
            second.client.sync.downloadSave(head.id, second.id, File(dir, "pulled"))
            val more = save(rom, second, slot, "more progress", keep = 5)
            assertFailsWith<RommException.Conflict> { second.client.uploadSave(more) }
            second.client.sync.noteHad(head.id, second.id)
            second.client.uploadSave(more)
            assertEquals(
                2,
                second.client.sync
                    .saves(listOf(rom), slot, second.id)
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
    fun uploadsAGameInChunksAndScansIt() =
        runBlocking {
            val device = signIn("upload-$unique", SignInScopes.of(uploadGames = true))
            val gba = device.client.platforms().single { it.slug == "gba" }
            val name = "SaveHalla Upload $unique.gba"
            val file = File(dir, name).also { it.writeBytes(ByteArray(GAME_BYTES) { index -> (index * 7).toByte() }) }
            val sent = mutableListOf<Long>()
            device.client.games.uploadGame(GameUpload(gba.id, file, chunkBytes = CHUNK_BYTES)) { sent += it }
            assertEquals(listOf(50L, 100L, 150L), sent)
            assertTrue(device.client.games.scan(listOf(gba.id)))
            val deadline = System.currentTimeMillis() + SCAN_WAIT_MS
            var found = false
            while (!found && System.currentTimeMillis() < deadline) {
                found =
                    device.client
                        .roms(gba.id, 0, PAGE)
                        .items
                        .any { it.fsName == name }
                if (!found) delay(MS_PER_SECOND)
            }
            assertTrue(found, "RomM's scan didn't add $name")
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

    private suspend fun signIn(
        name: String,
        scopes: List<String> = SignInScopes.of(uploadGames = false),
    ): Device {
        val code = anonymous.startDeviceSignIn(name, name, VERSION, scopes)
        val approval =
            buildJsonObject {
                put("user_code", code.userCode)
                putJsonArray(
                    "approved_scopes",
                ) { scopes.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
            }
        adminPost("api/auth/device/approve", approval.toString())
        repeat(POLLS) {
            when (val poll = anonymous.pollDeviceToken(code.deviceCode)) {
                is TokenPoll.Granted -> {
                    // A grant read wrong, such as scopes under another key, would turn game uploads off.
                    assertEquals(scopes.toSet(), poll.scopes)
                    return Device(RommClient(url, { poll.token }, http), poll.token, poll.deviceId, name)
                }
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
            .single { it.fsName == DISC }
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
        // What a device sends: RomM's own hash of the file, the MD5 of one that isn't a zip.
        return SaveUpload(
            rom,
            "dolphin_standalone",
            "2512",
            slot,
            device.id,
            FileHasher.hash(file).md5,
            keep,
            "SaveHalla Disc.zip",
            file,
        )
    }

    /** The sizes of the ROM's states called [name]. The client itself never lists states. */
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

    private companion object {
        const val VERSION = "0.0.0-itest"
        const val PAGE = 50

        /** An ID that no game has. */
        const val NO_GAME = 2_000_000_000
        const val POLLS = 10
        const val DISC = "SaveHalla Disc (USA).iso"
        const val CARTRIDGE = "SaveHalla Test (USA).gba"
        const val SCAN_WAIT_MS = 120_000L
        const val GAME_BYTES = 150
        const val CHUNK_BYTES = 64
        const val MS_PER_SECOND = 1_000L
        private val sharedDevices = mutableListOf<Device>()

        fun env(name: String): String =
            requireNotNull(System.getenv(name)) { "$name isn't set; run scripts/check-android.sh integration" }
    }
}
