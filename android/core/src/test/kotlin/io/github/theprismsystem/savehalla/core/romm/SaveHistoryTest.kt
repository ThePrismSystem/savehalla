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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    @Test
    fun aDeviceThatHadAnEarlierVersionOfASaveHadIt() {
        val at = "2026-12-22T10:00:00"
        assertTrue(DeviceSyncDto("dev-1", isCurrent = false, lastSyncedAt = "2026-12-21T10:00:00").hadSave(at))
        assertFalse(DeviceSyncDto("dev-1", isCurrent = false, lastSyncedAt = "${at}Z").hadSave(at))
        assertFalse(DeviceSyncDto("dev-1", isCurrent = false).hadSave(at))
    }

    @Test
    fun rommHearsThatADeviceHadASave() =
        runBlocking {
            answer(200, SAVE)
            client.sync.noteHad(70, "dev-1")
            val request = server.takeRequest()
            assertEquals("POST" to "/api/saves/70/downloaded", request.method to request.url.encodedPath)
            assertEquals("""{"device_id":"dev-1"}""", requireNotNull(request.body).utf8())
            answer(404, "{}")
            assertFailsWith<RommException.Http> { client.sync.noteHad(70, "dev-1") }
            Unit
        }

    @Test
    fun aSaveKeptApartSaysSoInItsLabels() =
        runBlocking {
            answer(200, SAVE.replaceFirst("{", """{"labels":["mine","${RommSave.SEPARATE}"],"""))
            answer(200, SAVE)
            val body = File(dir, "l.zip").also { it.writeText("save") }
            val upload = SaveUpload(12, "l", "1", "autosave", "dev-9", "c0ffee", 10, "L.zip", body, isSeparate = true)
            val saved = client.uploadSave(upload)
            assertEquals(null to true, saved.played to saved.isSeparate)
            server.takeRequest()
            val labels = requireNotNull(server.takeRequest().body).utf8()
            assertEquals("""{"labels":["mine","${RommSave.SEPARATE}"]}""", labels)
            answer(200, "[${SAVE.replaceFirst("{", labels.dropLast(1) + ",")}]")
            assertTrue(
                client.sync
                    .saves(listOf(12), "autosave", "dev-1")
                    .single()
                    .isSeparate,
            )
        }

    private companion object {
        const val SAVE =
            """{"id":70,"rom_id":12,"file_name":"L.zip","slot":"autosave","updated_at":"2026-12-22T10:00:00"}"""
    }
}
