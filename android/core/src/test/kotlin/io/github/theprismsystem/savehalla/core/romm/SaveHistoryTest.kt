package io.github.theprismsystem.savehalla.core.romm

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What RomM and SaveHalla tell each other of where a save comes from. */
class SaveHistoryTest {
    private val server = MockWebServer().also { it.start() }
    private val client = RommClient(server.url("/"), { "token" }, OkHttpClient())
    private val dir: File = Files.createTempDirectory("history").toFile()

    @AfterTest
    fun cleanUp() {
        server.close()
        dir.deleteRecursively()
    }

    private fun answer(
        code: Int,
        body: String,
    ) = server.enqueue(MockResponse(code = code, body = body))

    private fun saveWith(
        vararg labels: String,
        id: Int = 70,
    ) = SAVE.replace("\"id\":70", "\"id\":$id,\"labels\":[${labels.joinToString(",") { "\"$it\"" }}]")

    private fun upload(newest: Int = 69) =
        File(dir, "l.zip").also { it.writeText("save") }.let {
            SaveUpload(12, "l", "1", "autosave", "dev-9", "c0ffee", 10, "L.zip", it, madeFrom = MadeFrom(60, newest))
        }

    private fun labelsSent(): String {
        val request = server.takeRequest()
        assertEquals("/api/saves/70/labels", request.url.encodedPath)
        return requireNotNull(request.body).utf8()
    }

    @Test
    fun aSaveTellsWhichOneItWasMadeFrom() =
        runBlocking {
            answer(200, saveWith("mine"))
            answer(200, SAVE)
            assertEquals(60, client.uploadSave(upload()).madeFrom)
            server.takeRequest()
            assertEquals("""{"labels":["mine","Made from save 60"]}""", labelsSent())
            answer(200, "[${saveWith("mine", "Made from save 60")}]")
            val listed = client.sync.saves(listOf(12), "autosave", "dev-1")
            assertEquals(60, listed.single().madeFrom)
        }

    /** RomM answers with a save it had already, and that one was made from another. */
    @Test
    fun aSaveThatRommHadAlreadyKeepsWhatItSays() =
        runBlocking {
            answer(200, SAVE)
            assertNull(client.uploadSave(upload(newest = 70)).madeFrom)
            answer(200, saveWith("Made from save 55"))
            assertEquals(55, client.uploadSave(upload()).madeFrom)
            assertEquals(2, server.requestCount)
        }

    @Test
    fun anUploadWhoseAnswerGotLostStillTells() =
        runBlocking {
            val mine = """"origin_device_id":"dev-9","content_hash":"c0ffee","id":70"""
            answer(200, "[${SAVE.replace("\"id\":70", mine)}]")
            answer(200, SAVE)
            assertEquals(60, client.stored(upload())?.madeFrom)
            server.takeRequest()
            assertEquals("""{"labels":["Made from save 60"]}""", labelsSent())
        }

    @Test
    fun aLabelThatRommRefusesIsLeftOut() =
        runBlocking {
            answer(200, SAVE)
            answer(403, "{}")
            assertNull(client.uploadSave(upload()).madeFrom)
        }

    @Test
    fun onlyAWholeLabelTells() {
        assertEquals(7, MadeFrom.from(listOf("mine", "Made from save 7")))
        listOf("Made from save 7!", "made from save 7", "Made from save 99999999999").forEach {
            assertNull(MadeFrom.from(listOf(it)))
        }
    }

    private companion object {
        const val SAVE =
            """{"id":70,"rom_id":12,"file_name":"L.zip","slot":"autosave","updated_at":"2026-12-22T10:00:00"}"""
    }
}
