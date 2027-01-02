package io.github.theprismsystem.savehalla.core.romm

import io.github.theprismsystem.savehalla.core.signin.SignInScopes
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RommClientTest {
    private val server = MockWebServer().also { it.start() }
    private val http = OkHttpClient()
    private var token: String? = TOKEN
    private val client = RommClient(server.url("/"), { token }, http)
    private val dir: File = Files.createTempDirectory("romm").toFile()

    @AfterTest
    fun cleanUp() {
        server.close()
        dir.deleteRecursively()
    }

    private fun answer(
        code: Int,
        body: String,
    ) = server.enqueue(MockResponse(code = code, body = body))

    private fun file(
        name: String,
        text: String,
    ) = File(dir, name).also { it.writeText(text) }

    @Test
    fun onlyUnreachableAnd5xxRetry() {
        assertTrue(RommException.Unreachable(IOException("down")).retryable)
        assertTrue(RommException.Http(500, null).retryable)
        assertTrue(RommException.Http(503, "busy").retryable)
        listOf(408, 425, 429).forEach { assertTrue(RommException.Http(it, null).retryable, "$it") }
        assertFalse(RommException.Http(499, null).retryable)
        assertFalse(RommException.Blocked().retryable)
        assertFalse(RommException.Http(413, "too large").retryable)
        assertFalse(RommException.Unauthorized().retryable)
        assertFalse(RommException.Conflict("moved on").retryable)
    }

    @Test
    fun heartbeatReadsVersion() =
        runBlocking {
            answer(200, """{"SYSTEM":{"VERSION":"5.5.2","GIT_BRANCH":null,"SHOW_SETUP_WIZARD":false},"OIDC":{}}""")
            assertEquals(Heartbeat("5.5.2", server.url("/")), client.heartbeat())
            val request = server.takeRequest()
            assertEquals("/api/heartbeat", request.url.encodedPath)
            assertNull(request.headers["Authorization"])
        }

    @Test
    fun answerCutOffMidwayIsUnreachable() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .body("""{"SYSTEM":{"VERSION":"5.5.2"}}""")
                    .onResponseBody(SocketEffect.CloseSocket())
                    .build(),
            )
            assertFailsWith<RommException.Unreachable> { client.heartbeat() }
            Unit
        }

    @Test
    fun deviceSignInSendsScopes() =
        runBlocking {
            answer(
                201,
                """{"device_code":"dc","user_code":"ABCD-EFGH","verification_path":"/pair",""" +
                    """"verification_path_complete":"/pair?code=ABCD-EFGH","expires_in":600,"interval":5}""",
            )
            val code = client.startDeviceSignIn("id-1", "Thor", "0.1.0", SignInScopes.of(uploadGames = false))
            assertEquals(DeviceCode("dc", "ABCD-EFGH", "/pair?code=ABCD-EFGH", 600, 5), code)
            val request = server.takeRequest()
            assertEquals("/api/auth/device/init", request.url.encodedPath)
            val body = Json.parseToJsonElement(requireNotNull(request.body).utf8()).jsonObject
            assertEquals(
                listOf(
                    "me.read",
                    "roms.read",
                    "platforms.read",
                    "assets.read",
                    "assets.write",
                    "devices.read",
                    "devices.write",
                ),
                body.getValue("requested_scopes").jsonArray.map { it.jsonPrimitive.content },
            )
            assertEquals("id-1", body.getValue("client_device_identifier").jsonPrimitive.content)
            assertEquals("Thor", body.getValue("name").jsonPrimitive.content)
            assertEquals("SaveHalla", body.getValue("client").jsonPrimitive.content)
            assertEquals("0.1.0", body.getValue("client_version").jsonPrimitive.content)
        }

    @Test
    fun signInRejectsAMissingScopesField(): Unit =
        runBlocking {
            // Read as no scopes, a renamed field would turn game uploads off at every sign-in without a word.
            answer(200, """{"access_token":"tok","device_id":"dev-9","expires_at":null}""")
            assertFailsWith<RommException.Http> { client.pollDeviceToken("dc") }
        }

    @Test
    fun pollMapsEveryOutcome() =
        runBlocking {
            answer(400, """{"detail":"authorization_pending"}""")
            answer(400, """{"detail":"slow_down"}""")
            answer(400, """{"detail":"access_denied"}""")
            answer(400, """{"detail":"expired_token"}""")
            answer(
                200,
                """{"id":3,"access_token":"tok","device_id":"dev-9",""" +
                    """"scopes":["roms.read","roms.write"],"expires_at":null}""",
            )
            val results = List(5) { client.pollDeviceToken("dc") }
            assertEquals(
                listOf(
                    TokenPoll.Pending,
                    TokenPoll.SlowDown,
                    TokenPoll.Denied,
                    TokenPoll.Expired,
                    TokenPoll.Granted("tok", "dev-9", null, setOf("roms.read", "roms.write")),
                ),
                results,
            )
            assertEquals("""{"device_code":"dc"}""", requireNotNull(server.takeRequest().body).utf8())
        }

    @Test
    fun pollWithUnknownDetailIsAnError() =
        runBlocking {
            answer(400, """{"detail":"something_else"}""")
            assertFailsWith<RommException.Http> { client.pollDeviceToken("dc") }
            Unit
        }

    @Test
    fun platformsAreListed() =
        runBlocking {
            answer(200, """[{"id":4,"slug":"ngc","name":"GameCube","fs_slug":"ngc","rom_count":1}]""")
            assertEquals(listOf(RommPlatform(4, "ngc", "GameCube", romCount = 1)), client.platforms())
        }

    @Test
    fun romsCollectsAllHashesLowerCase() =
        runBlocking {
            answer(
                200,
                """{"items":[{"id":12,"name":"Luigi's Mansion","fs_name":"Luigi (USA).iso","platform_slug":"ngc",""" +
                    """"title_id":"475A4C45","regions":["USA"],"revision":null,"crc_hash":"ABCD1234",""" +
                    """"md5_hash":"AA","sha1_hash":null,"files":[{"crc_hash":"FFEE0011","md5_hash":"BB",""" +
                    """"sha1_hash":"CC","file_size_bytes":1459978240}],"fs_size_bytes":1459978241}],""" +
                    """"total":31,"limit":1,"offset":0,"char_index":{},"rom_id_index":[]}""",
            )
            val page = client.roms(platformId = 4, offset = 0, limit = 1)
            assertEquals(31, page.total)
            val rom = page.items.single()
            assertEquals(
                CatalogRom(
                    12,
                    "Luigi's Mansion",
                    "Luigi (USA).iso",
                    "ngc",
                    "475A4C45",
                    listOf("USA"),
                    null,
                    setOf("abcd1234", "aa", "ffee0011", "bb", "cc"),
                    setOf(1459978240, 1459978241),
                ),
                rom,
            )
            val url = server.takeRequest().url
            assertEquals("/api/roms", url.encodedPath)
            assertEquals("4", url.queryParameter("platform_ids"))
            assertEquals("true", url.queryParameter("with_files"))
            assertEquals("0", url.queryParameter("offset"))
            assertEquals("1", url.queryParameter("limit"))
        }

    @Test
    fun savedRomsAreThoseWithASharedSaveOrAState() =
        runBlocking {
            answer(200, """[{"id":1,"rom_id":12,"file_name":"a"},{"id":2,"rom_id":12,"file_name":"b"}]""")
            answer(200, """[{"id":9,"rom_id":40,"file_name":"c"}]""")
            assertEquals(setOf(12, 40), client.savedRoms())
            val saves = server.takeRequest().url
            assertEquals("/api/saves" to "autosave", saves.encodedPath to saves.queryParameter("slot"))
            assertEquals("/api/states", server.takeRequest().url.encodedPath)
            answer(200, "[]")
            assertEquals(emptySet(), client.savedRoms(states = false))
            assertEquals("/api/saves", server.takeRequest().url.encodedPath)
            assertEquals(3, server.requestCount)
        }

    @Test
    fun romPageWithoutTotalSaysSo() =
        runBlocking {
            answer(200, """{"items":[],"total":null,"limit":50,"offset":0,"char_index":{},"rom_id_index":[]}""")
            assertEquals(RomPage(emptyList(), null), client.roms(4, 0, 50))
        }

    @Test
    fun uploadSaveSendsQueryAndMultipart() =
        runBlocking {
            answer(200, SAVE)
            val body = file("unit.zip", "zipped save")
            val saved =
                client.uploadSave(
                    SaveUpload(12, "dolphin_standalone", "2512", "Thor", "dev-9", "c0ffee", 10, "Luigi.zip", body),
                )
            assertEquals(
                RommSave(70, "Luigi.zip", "Thor", "2026-12-22T10:00:00", "c0ffee", 12, "dolphin_standalone", null),
                saved,
            )
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            val url = request.url
            assertEquals("/api/saves", url.encodedPath)
            mapOf(
                "rom_id" to "12",
                "emulator" to "dolphin_standalone",
                "emulator_version" to "2512",
                "slot" to "Thor",
                "device_id" to "dev-9",
                "content_hash" to "c0ffee",
                "autocleanup" to "true",
                "autocleanup_limit" to "10",
            ).forEach { (name, value) -> assertEquals(value, url.queryParameter(name), name) }
            val multipart = requireNotNull(request.body).utf8()
            assertTrue("name=\"saveFile\"; filename=\"Luigi.zip\"" in multipart, multipart)
            assertTrue("zipped save" in multipart)
        }

    @Test
    fun acceptedUploadWithAnUnreadableAnswerIsFoundInTheSlot() =
        runBlocking {
            // RomM took the upload, but its answer didn't arrive whole: uploading again would add a copy.
            answer(200, "<html>proxy timeout</html>")
            answer(
                200,
                "[" + listed(71, "dev-9", "10:04", hash = "C0FFEE") + "," + listed(70, "dev-9", "10:00") + "]",
            )
            val body = file("unit.zip", "x")
            val saved =
                client.uploadSave(
                    SaveUpload(12, "eden", "0.1", "autosave", "dev-9", "c0ffee", null, "x.zip", body),
                )
            assertEquals(71, saved.id)
            server.takeRequest()
            val listing = server.takeRequest().url
            assertEquals("/api/saves", listing.encodedPath)
            assertEquals("autosave", listing.queryParameter("slot"))
        }

    @Test
    fun unreadableAnswerWithNothingFromThisDeviceStaysAnError() =
        runBlocking {
            answer(200, "<html>proxy timeout</html>")
            answer(200, "[" + listed(80, "dev-2", "10:05") + "]")
            val body = file("unit.zip", "x")
            val error =
                assertFailsWith<RommException.Http> {
                    client.uploadSave(SaveUpload(12, "eden", "0.1", "autosave", "dev-9", "c0ffee", null, "x.zip", body))
                }
            assertEquals(200, error.code)
        }

    @Test
    fun anOlderSaveOfThisDeviceIsNotTakenForTheUpload() =
        runBlocking {
            // RomM never stored the upload: what's newest here is the save from the time before.
            answer(200, "<html>proxy timeout</html>")
            answer(200, "[" + listed(70, "dev-9", "10:00") + "]")
            val body = file("unit.zip", "x")
            assertFailsWith<RommException.Http> {
                client.uploadSave(SaveUpload(12, "eden", "0.1", "autosave", "dev-9", "c0ffee", null, "x.zip", body))
            }
            assertEquals(2, server.requestCount)
        }

    @Test
    fun aMatchBelowANewerSaveIsNotTakenForTheUpload() =
        runBlocking {
            // The player put an older save back. RomM has it from the first time, below another device's.
            answer(200, "<html>proxy timeout</html>")
            answer(
                200,
                "[" + listed(80, "dev-2", "10:05") + "," + listed(70, "dev-9", "10:00", hash = "c0ffee") + "]",
            )
            val body = file("unit.zip", "x")
            assertFailsWith<RommException.Http> {
                client.uploadSave(SaveUpload(12, "eden", "0.1", "autosave", "dev-9", "c0ffee", null, "x.zip", body))
            }
            Unit
        }

    private fun listed(
        id: Int,
        device: String,
        at: String,
        hash: String = "h$id",
    ) = """{"id":$id,"rom_id":12,"file_name":"x.zip","slot":"autosave","updated_at":"2026-12-22T$at:00",""" +
        """"content_hash":"$hash","emulator":"eden","origin_device_id":"$device"}"""

    @Test
    fun uploadSaveWithoutKeepTurnsCleanupOff() =
        runBlocking {
            answer(200, SAVE)
            val body = file("unit.zip", "x")
            client.uploadSave(SaveUpload(12, "eden", "0.1", "Thor", "dev-9", "c0ffee", null, "x.zip", body))
            val url = server.takeRequest().url
            assertEquals("false", url.queryParameter("autocleanup"))
            assertNull(url.queryParameter("autocleanup_limit"))
        }

    @Test
    fun uploadStateSendsMultipart() =
        runBlocking {
            answer(200, """{"id":5,"file_name":"GZLE01.s03","updated_at":"2026-12-22T10:00:00","rom_id":12}""")
            val body = file("GZLE01.s03", "state bytes")
            val state = client.uploadState(StateUpload(12, "dolphin_standalone", "2512", "dev-9", "GZLE01.s03", body))
            assertEquals(RommState(5, "GZLE01.s03", "2026-12-22T10:00:00", 12, null, null, null), state)
            val request = server.takeRequest()
            assertEquals("/api/states", request.url.encodedPath)
            assertEquals("12", request.url.queryParameter("rom_id"))
            assertEquals("dolphin_standalone", request.url.queryParameter("emulator"))
            assertEquals("2512", request.url.queryParameter("emulator_version"))
            assertEquals("dev-9", request.url.queryParameter("device_id"))
            assertTrue("name=\"stateFile\"; filename=\"GZLE01.s03\"" in requireNotNull(request.body).utf8())
        }

    @Test
    fun aStatesMakerIsKeptAsItsCore() =
        runBlocking {
            answer(
                200,
                """{"id":5,"file_name":"a.p2s","updated_at":"2026-12-22T10:00:00","rom_id":12,"core":"armsx2"}""",
            )
            val body = file("a.p2s", "state bytes")
            val state =
                client.uploadState(StateUpload(12, "pcsx2_standalone", "1", "dev-9", "a.p2s", body, maker = "armsx2"))
            assertEquals("armsx2", state.maker)
            assertEquals("armsx2", server.takeRequest().url.queryParameter("core"))
        }

    @Test
    fun savesOfASlot() =
        runBlocking {
            answer(200, "[$SAVE]")
            assertEquals(
                listOf(
                    RommSave(70, "Luigi.zip", "Thor", "2026-12-22T10:00:00", "c0ffee", 12, "dolphin_standalone", null),
                ),
                client.sync.saves(listOf(12), "Thor", "dev-9"),
            )
            val url = server.takeRequest().url
            assertEquals("12", url.queryParameter("rom_ids"))
            assertEquals("Thor", url.queryParameter("slot"))
        }

    @Test
    fun listsSavesOfManyGamesInPages() =
        runBlocking {
            answer(200, "[$SAVE]")
            answer(200, "[]")
            answer(200, "[]")
            val saves = client.sync.saves((1..250).toList(), "autosave", "dev-1")
            assertEquals(listOf(70), saves.map { it.id })
            val pages = List(3) { server.takeRequest().url }
            assertEquals(listOf(100, 100, 50), pages.map { it.queryParameterValues("rom_ids").size })
            assertEquals("250", pages.last().queryParameterValues("rom_ids").last())
            pages.forEach {
                assertEquals("/api/saves", it.encodedPath)
                assertEquals("autosave", it.queryParameter("slot"))
            }
        }

    @Test
    fun noGamesAsksNothing() =
        runBlocking {
            assertEquals(emptyList(), client.sync.saves(emptyList(), "autosave", "dev-1"))
            assertEquals(emptyList(), client.sync.states(emptyList()))
            assertEquals(0, server.requestCount)
        }

    @Test
    fun listsStates() =
        runBlocking {
            answer(200, "[$STATE]")
            assertEquals(
                listOf(RommState(5, "GSHE01.s01", "2026-12-22T10:00:00", 12, "9e10", "dolphin_standalone", "dev-1")),
                client.sync.states(listOf(12, 13)),
            )
            val url = server.takeRequest().url
            assertEquals("/api/states", url.encodedPath)
            assertEquals(listOf("12", "13"), url.queryParameterValues("rom_ids"))
        }

    @Test
    fun downloadSaveSendsTheDevice() =
        runBlocking {
            answer(200, "unit bytes")
            val into = File(dir, "pulled.zip")
            client.sync.downloadSave(70, "dev-9", into)
            assertEquals("unit bytes", into.readText())
            val url = server.takeRequest().url
            assertEquals("/api/saves/70/content", url.encodedPath)
            assertEquals("dev-9", url.queryParameter("device_id"))
            assertEquals("false", url.queryParameter("optimistic"))
            assertNull(url.queryParameter("core"))
        }

    @Test
    fun downloadStateWritesTheFile() =
        runBlocking {
            answer(200, "state bytes")
            val into = File(dir, "GSHE01.s01")
            client.sync.downloadState(5, into)
            assertEquals("state bytes", into.readText())
            assertEquals("/api/states/5/content", server.takeRequest().url.encodedPath)
        }

    @Test
    fun tokenThatCantBeReadIsWorthRetrying() =
        runBlocking<Unit> {
            val broken = RommClient(server.url("/"), { throw IOException("keystore not ready") }, http)
            // A raw IOException would escape every caller that handles RommException.
            assertTrue(assertFailsWith<RommException> { broken.platforms() }.retryable)
        }

    @Test
    fun downloadThatCantBeWrittenIsNotUnreachable() =
        runBlocking {
            answer(200, "unit bytes")
            // Where the file can't be made, as on a full or read-only card.
            val into = File(dir, "missing folder/pulled.zip")
            val error = assertFailsWith<DownloadNotWritten> { client.sync.downloadSave(70, "dev-9", into) }
            assertTrue(error.message.orEmpty().startsWith("Couldn't write pulled.zip on this device"), error.message)
        }

    @Test
    fun htmlPageInsteadOfASaveIsNotWritten() =
        runBlocking {
            // A sign-in page in front of RomM, sent with a 200 in place of the save.
            server.enqueue(
                MockResponse
                    .Builder()
                    .addHeader("Content-Type", "text/html; charset=utf-8")
                    .body("<html>Sign in to continue</html>")
                    .build(),
            )
            val into = File(dir, "pulled.zip")
            val error = assertFailsWith<RommException.Http> { client.sync.downloadSave(70, "dev-9", into) }
            assertEquals("RomM answered 200: a web page in place of the file", error.message)
            assertFalse(into.exists())
        }

    @Test
    fun downloadUnauthorizedThrows() =
        runBlocking {
            answer(401, """{"detail":"Invalid token"}""")
            val into = File(dir, "pulled.zip")
            assertFailsWith<RommException.Unauthorized> { client.sync.downloadSave(70, "dev-9", into) }
            assertFalse(into.exists())
        }

    @Test
    fun downloadOfAMissingSaveIsHttp() =
        runBlocking {
            answer(404, """{"detail":"Save with ID 70 not found"}""")
            val error = assertFailsWith<RommException.Http> { client.sync.downloadState(70, File(dir, "x")) }
            assertEquals(404, error.code)
        }

    @Test
    fun uploadCanOverwrite() =
        runBlocking {
            answer(200, SAVE)
            answer(200, SAVE)
            val body = file("unit.zip", "x")
            val upload = SaveUpload(12, "eden", "0.1", "autosave", "dev-9", "c0ffee", null, "x.zip", body)
            client.uploadSave(upload)
            client.uploadSave(upload.copy(overwrite = true))
            assertEquals("false", server.takeRequest().url.queryParameter("overwrite"))
            assertEquals("true", server.takeRequest().url.queryParameter("overwrite"))
        }

    @Test
    fun uploadConflictIs409() =
        runBlocking {
            answer(409, """{"detail":"The slot changed since this device last synced"}""")
            val body = file("unit.zip", "x")
            val upload = SaveUpload(12, "eden", "0.1", "autosave", "dev-9", "c0ffee", null, "x.zip", body)
            val error = assertFailsWith<RommException.Conflict> { client.uploadSave(upload) }
            assertEquals("The slot changed since this device last synced", error.detail)
        }

    @Test
    fun bearerTokenSent() =
        runBlocking {
            answer(200, "[]")
            answer(200, "[]")
            client.platforms()
            assertEquals("Bearer $TOKEN", server.takeRequest().headers["Authorization"])
            token = null
            client.platforms()
            assertNull(server.takeRequest().headers["Authorization"])
        }

    @Test
    fun unauthorizedOn401() =
        runBlocking {
            answer(401, """{"detail":"Invalid token"}""")
            answer(403, """{"detail":"Forbidden"}""")
            assertFailsWith<RommException.Unauthorized> { client.platforms() }
            assertFailsWith<RommException.Unauthorized> { client.platforms() }
            Unit
        }

    @Test
    fun httpOnOtherErrors() =
        runBlocking {
            answer(500, "Internal Server Error")
            answer(422, """{"detail":[{"loc":["query","rom_id"],"msg":"field required"}]}""")
            val plain = assertFailsWith<RommException.Http> { client.platforms() }
            assertEquals(500, plain.code)
            assertNull(plain.detail)
            val validation = assertFailsWith<RommException.Http> { client.platforms() }
            assertEquals(422, validation.code)
            assertTrue(validation.detail.orEmpty().contains("field required"))
        }

    @Test
    fun unreachableWhenServerDown() =
        runBlocking {
            val url = server.url("/")
            server.close()
            assertFailsWith<RommException.Unreachable> { RommClient(url, { TOKEN }, http).platforms() }
            Unit
        }

    @Test
    fun badJsonIsAnError() =
        runBlocking {
            answer(200, "not json")
            assertFailsWith<RommException.Http> { client.platforms() }
            Unit
        }

    @Test
    fun exceptionTextHasNoTokenOrUrl() =
        runBlocking {
            val url = server.url("/")
            answer(401, """{"detail":"Invalid token"}""")
            answer(409, """{"detail":"conflict"}""")
            answer(500, "")
            val body = file("unit.zip", "x")
            val errors =
                listOf(
                    runCatching { client.platforms() },
                    runCatching { client.uploadSave(SaveUpload(1, "eden", "0", "s", "d", "h", 1, "x.zip", body)) },
                    runCatching { client.platforms() },
                    runCatching {
                        server.close()
                        RommClient(url, { TOKEN }, http).platforms()
                    },
                ).map { requireNotNull(it.exceptionOrNull()) }
            errors.forEach { error ->
                val text = "${error.message} $error"
                assertFalse(TOKEN in text, text)
                assertFalse(url.host in text && url.port.toString() in text, text)
                assertFalse(url.toString().trimEnd('/') in text, text)
            }
        }

    /** The save may be in RomM by then. See [RommClient.uploadSave]. */
    @Test
    fun onlyALostAnswerMayHaveWorked() {
        assertTrue(RommException.Unreachable(SocketTimeoutException("timeout")).mayHaveWorked)
        assertFalse(RommException.Unreachable(IOException("refused")).mayHaveWorked)
        assertFalse(RommException.Http(500, "broken").mayHaveWorked)
    }

    private companion object {
        const val TOKEN = "rmm_secret_token_value"
        const val SAVE =
            """{"id":70,"rom_id":12,"file_name":"Luigi.zip","slot":"Thor","updated_at":"2026-12-22T10:00:00",""" +
                """"content_hash":"c0ffee","emulator":"dolphin_standalone"}"""
        const val STATE =
            """{"id":5,"rom_id":12,"file_name":"GSHE01.s01","updated_at":"2026-12-22T10:00:00",""" +
                """"content_hash":"9e10","emulator":"dolphin_standalone","origin_device_id":"dev-1"}"""
    }

    @Test
    fun savesNameTheDeviceEachCameFrom() =
        runBlocking {
            val syncs =
                """"device_syncs":[{"device_id":"dev-1","device_name":"Thor",""" +
                    """"last_synced_at":"2026-12-22T10:00:00","is_untracked":false,"is_current":false},""" +
                    """{"device_id":"dev-2","device_name":"Odin",""" +
                    """"last_synced_at":"2026-12-22T10:00:00","is_untracked":false,"is_current":true}]"""
            answer(200, "[${SAVE.dropLast(1)},\"origin_device_id\":\"dev-2\",$syncs}]")
            // RomM hides other devices from a device's token, but names each in the save's syncs.
            val save = client.sync.saves(listOf(12), "autosave", "dev-1").single()
            assertEquals("Odin", save.originDeviceName)
            // It makes up a sync for the device that asks. That one never had the save.
            assertEquals(setOf("dev-2"), save.syncedBy)
            assertFalse(save.isShared)
            assertEquals("dev-1", server.takeRequest().url.queryParameter("device_id"))
        }

    @Test
    fun anUploadIsLabelledBesideThePlayersOwnLabels() =
        runBlocking {
            answer(200, SAVE.replaceFirst("{", """{"labels":["mine","Played 2020-01-01 00:00 UTC in Old"],"""))
            answer(200, SAVE)
            val played = Played(1_798_736_700_000, "Dolphin")
            assertEquals(played, client.uploadSave(playedUpload(played)).played)
            server.takeRequest()
            val labels = server.takeRequest()
            assertEquals("PUT", labels.method)
            assertEquals("/api/saves/70/labels", labels.url.encodedPath)
            assertEquals("""{"labels":["mine","${played.label}"]}""", requireNotNull(labels.body).utf8())
        }

    @Test
    fun anUploadWhoseLabelFailsIsStillUploaded() =
        runBlocking {
            answer(200, SAVE)
            answer(404, "{}")
            val saved = client.uploadSave(playedUpload(Played(0, "Dolphin")))
            assertEquals(70 to null, saved.id to saved.played)
        }

    private fun playedUpload(played: Played) =
        SaveUpload(12, "l", "1", "Thor", "dev-9", "c0ffee", 10, "L.zip", file("l.zip", "save"), played = played)

    @Test
    fun aGameIsReadByItsId() =
        runBlocking {
            answer(200, """{"id":12,"fs_name":"a.gba","platform_slug":"gba","title_id":"42504545"}""")
            assertEquals("42504545", client.rom(12)?.titleId)
            assertEquals("/api/roms/12", server.takeRequest().url.encodedPath)
            answer(404, "{}")
            assertNull(client.rom(13))
            answer(500, "{}")
            assertFailsWith<RommException.Http> { client.rom(13) }
            Unit
        }

    @Test
    fun aGameWithoutAFileInRommSaysSo() =
        runBlocking {
            val game = { more: String -> """{"id":1,"fs_name":"a.gba","platform_slug":"gba"$more}""" }
            answer(
                200,
                """{"items":[${game("")},${game(""","missing_from_fs":true""")},${game(""","is_physical":true""")}]}""",
            )
            assertEquals(listOf(true, false, false), client.roms(3, 0, 10).items.map { it.hasFile })
        }
}
