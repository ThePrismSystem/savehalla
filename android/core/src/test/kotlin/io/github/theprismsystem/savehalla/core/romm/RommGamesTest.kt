package io.github.theprismsystem.savehalla.core.romm

import io.github.theprismsystem.savehalla.core.upload.GameUpload
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import java.io.File
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RommGamesTest {
    private val server = MockWebServer().also { it.start() }
    private val games = RommClient(server.url("/"), { "token" }, OkHttpClient()).games
    private val dir: File = Files.createTempDirectory("games").toFile()

    @AfterTest
    fun cleanUp() {
        server.close()
        dir.deleteRecursively()
    }

    private fun answer(
        code: Int,
        body: String = "",
    ) = server.enqueue(MockResponse(code = code, body = body))

    private fun file(
        name: String,
        bytes: Int,
    ) = File(dir, name).also { file -> file.writeBytes(ByteArray(bytes) { it.toByte() }) }

    private fun json(request: RecordedRequest) = Json.parseToJsonElement(requireNotNull(request.body).utf8()).jsonObject

    @Test
    fun uploadSendsEveryChunkThenCompletes() =
        runBlocking {
            answer(201, """{"upload_id":"u1"}""")
            repeat(3) { answer(200, """{"received":1,"total":3}""") }
            answer(201)
            val sent = mutableListOf<Long>()
            games.uploadGame(GameUpload(7, file("Quest.gba", 10), chunkBytes = 4)) { sent += it }
            val start = server.takeRequest()
            assertEquals("/api/roms/upload/start", start.url.encodedPath)
            assertEquals("7", start.headers["x-upload-platform"])
            assertEquals("Quest.gba", start.headers["x-upload-filename"])
            assertEquals("10", start.headers["x-upload-total-size"])
            assertEquals("3", start.headers["x-upload-total-chunks"])
            assertEquals("Quest.gba", json(start).getValue("filename").jsonPrimitive.content)
            assertFalse("rom_id" in json(start))
            val chunks = List(3) { server.takeRequest() }
            assertEquals(listOf("PUT"), chunks.map { it.method }.distinct())
            assertEquals(listOf("/api/roms/upload/u1"), chunks.map { it.url.encodedPath }.distinct())
            assertEquals(listOf("0", "1", "2"), chunks.map { it.headers["x-chunk-index"] })
            assertEquals(listOf(4L, 4L, 2L), chunks.map { requireNotNull(it.body).size.toLong() })
            assertEquals(listOf<Byte>(8, 9), requireNotNull(chunks[2].body).toByteArray().toList())
            assertEquals("/api/roms/upload/u1/complete", server.takeRequest().url.encodedPath)
            assertEquals(listOf(4L, 8L, 10L), sent)
        }

    @Test
    fun interruptedUploadCancelsTheSession() =
        runBlocking {
            answer(201, """{"upload_id":"u2"}""")
            answer(200, """{"received":1,"total":2}""")
            answer(500, """{"detail":"disk full"}""")
            answer(204)
            assertFailsWith<RommException.Http> {
                games.uploadGame(
                    GameUpload(7, file("Quest.gba", 8), chunkBytes = 4),
                ) {}
            }
            repeat(3) { server.takeRequest() }
            val cancel = server.takeRequest()
            assertEquals("POST", cancel.method)
            assertEquals("/api/roms/upload/u2/cancel", cancel.url.encodedPath)
        }

    @Test
    fun emptyFileTakesNoChunks() =
        runBlocking {
            answer(201, """{"upload_id":"u3"}""")
            answer(201)
            games.uploadGame(GameUpload(7, file("Empty.gba", 0))) {}
            assertEquals("0", server.takeRequest().headers["x-upload-total-chunks"])
            assertEquals("/api/roms/upload/u3/complete", server.takeRequest().url.encodedPath)
        }

    @Test
    fun fileForAGameGoesIntoItsFolder() =
        runBlocking {
            answer(201, """{"upload_id":"u4"}""")
            answer(200, "{}")
            answer(201)
            games.uploadGame(GameUpload(5, file("Game (Track 1).bin", 3), romId = 40)) {}
            assertEquals(40, json(server.takeRequest()).getValue("rom_id").jsonPrimitive.int)
        }

    @Test
    fun nameRommCannotTakeInAHeaderGoesInTheBody() =
        runBlocking {
            answer(201, """{"upload_id":"u5"}""")
            answer(200, "{}")
            answer(201)
            games.uploadGame(GameUpload(3, file("Pokémon.gba", 2))) {}
            val start = server.takeRequest()
            assertEquals("Pok_mon.gba", start.headers["x-upload-filename"])
            assertEquals("Pokémon.gba", json(start).getValue("filename").jsonPrimitive.content)
        }

    @Test
    fun scanAsksForTheUploadedPlatforms() =
        runBlocking {
            answer(202, """{"task_name":"scan","task_id":"t1","status":"queued"}""")
            assertTrue(games.scan(listOf(3, 5)))
            val request = server.takeRequest()
            assertEquals("/api/tasks/scan", request.url.encodedPath)
            assertEquals("quick", json(request).getValue("type").jsonPrimitive.content)
            assertEquals(listOf(3, 5), json(request).getValue("platforms").jsonArray.map { it.jsonPrimitive.int })
        }

    @Test
    fun scanRommRefusesOrIsBusyWithIsNotAnError() =
        runBlocking {
            answer(403, """{"detail":"Forbidden"}""")
            answer(409, """{"detail":"A scan is already running"}""")
            assertFalse(games.scan(listOf(3)))
            assertFalse(games.scan(listOf(3)))
        }

    @Test
    fun platformsAreRommsOwn() =
        runBlocking {
            answer(200, """[{"id":3,"slug":"gba","name":"Game Boy Advance"}]""")
            assertEquals(listOf(RommPlatform(3, "gba", "Game Boy Advance")), games.platforms())
        }

    @Test
    fun aFileRommAlreadyHasIsNotSent() =
        runBlocking {
            answer(400, """{"detail":"File Quest.gba already exists"}""")
            assertFalse(games.uploadGame(GameUpload(7, file("Quest.gba", 4))) {})
            answer(409, """{"detail":"The rom's folder has this file"}""")
            assertFalse(games.uploadGame(GameUpload(7, file("Track 2.bin", 4), romId = 9)) {})
            assertEquals(2, server.requestCount)
            answer(400, """{"detail":"Platform not found"}""")
            assertFailsWith<RommException.Http> { games.uploadGame(GameUpload(8, file("Other.gba", 4))) {} }
            Unit
        }

    @Test
    fun rommGetsTimeToJoinTheParts() =
        runBlocking {
            val hasty = OkHttpClient.Builder().readTimeout(Duration.ofMillis(200)).build()
            answer(201, """{"upload_id":"u3"}""")
            answer(200, """{"received":1,"total":1}""")
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(201)
                    .headersDelay(600, TimeUnit.MILLISECONDS)
                    .build(),
            )
            RommClient(server.url("/"), { "token" }, hasty).games.uploadGame(GameUpload(7, file("Big.iso", 4))) {}
            assertEquals(3, server.requestCount)
        }
}
