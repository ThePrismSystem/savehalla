package io.github.theprismsystem.savehalla.core.update

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** GitHub over HTTPS, with a certificate made for the test. */
internal class FakeGitHub : AutoCloseable {
    private val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
    val server = MockWebServer()
    private val client: OkHttpClient

    init {
        val serverSide = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientSide = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        server.useHttps(serverSide.sslSocketFactory())
        server.start()
        client = OkHttpClient.Builder().sslSocketFactory(clientSide.sslSocketFactory(), clientSide.trustManager).build()
    }

    val url get() = server.url("/").toString().trimEnd('/')
    val releases get() = GitHubReleases(client, server.url("/releases"))

    fun answer(
        body: String,
        code: Int = 200,
    ) = server.enqueue(
        MockResponse
            .Builder()
            .code(code)
            .body(body)
            .build(),
    )

    override fun close() = server.close()
}

class GitHubReleasesTest {
    @get:Rule
    val temp = TemporaryFolder()
    private val dir get() = temp.root
    private lateinit var github: FakeGitHub

    @Before
    fun start() {
        github = FakeGitHub()
    }

    @After
    fun stop() = github.close()

    private fun json(
        tag: String,
        files: List<String>,
        draft: Boolean = false,
    ) = files.joinToString(
        ",",
        """{"tag_name":"$tag","draft":$draft,"published_at":"2026-12-31T06:20:41Z","body":"### Added","assets":[""",
        "]}",
    ) { """{"name":"$it","size":5,"browser_download_url":"https://example.com/$it"}""" }

    private fun files(version: String) = listOf("savehalla-$version.apk", "savehalla-$version.apk.sha256", "other.txt")

    @Test
    fun listsTheReleasesThatHaveTheirFiles() =
        runTest {
            val whole = json("v0.1.0", files("0.1.0"))
            val building = json("v0.2.0", listOf("savehalla-0.2.0.apk"))
            val draft = json("v0.3.0", files("0.3.0"), draft = true)
            val other = json("nightly", files("nightly"))
            val old = json("v0.0.9", listOf("savehalla-0.0.9.apk.sha256"))
            github.answer("[$whole,$building,$draft,$other,$old]")
            val apk = "https://example.com/savehalla-0.1.0.apk"
            val expected = Release("0.1.0", 100_900, "2026-12-31T06:20:41Z", "### Added", apk, "$apk.sha256", 5)
            assertEquals(listOf(expected), github.releases.list())
        }

    @Test
    fun aReleaseWithoutNotesOrATimeIsListed() =
        runTest {
            val apk = """{"name":"savehalla-0.1.0.apk","browser_download_url":"https://e.com/a"}"""
            val hash = """{"name":"savehalla-0.1.0.apk.sha256","browser_download_url":"https://e.com/b"}"""
            github.answer("""[{"tag_name":"v0.1.0","body":null,"assets":[$apk,$hash]}]""")
            val release = github.releases.list().single()
            assertEquals("" to "", release.notes to release.publishedAt)
        }

    @Test
    fun aRequestTellsNothingOfThePlayer() =
        runTest {
            github.answer("[]")
            github.releases.list()
            val headers =
                github.server
                    .takeRequest()
                    .headers
                    .names()
                    .map { it.lowercase() }
                    .toSet()
            val plain = setOf(":authority", ":scheme", "host", "connection", "accept-encoding", "user-agent")
            assertEquals(emptySet(), headers - plain)
        }

    @Test
    fun busyIsToldApart() =
        runTest {
            listOf(403, 429).forEach { code ->
                github.answer("", code)
                assertFailsWith<UpdateException.Busy> { github.releases.list() }
            }
        }

    @Test
    fun anAnswerThatIsNoListIsUnusable() =
        runTest {
            github.answer("<html>")
            assertFailsWith<UpdateException.Unusable> { github.releases.list() }
            github.answer("", 500)
            assertFailsWith<UpdateException.Unusable> { github.releases.list() }
        }

    @Test
    fun noAnswerIsUnreachable() =
        runTest {
            val releases = github.releases
            github.close()
            assertFailsWith<UpdateException.Unreachable> { releases.list() }
        }

    @Test
    fun readsTheChecksumOfASha256sumFile() =
        runTest {
            github.answer("AB".repeat(32) + "  savehalla.apk\n")
            assertEquals("ab".repeat(32), github.releases.sha256(release("v0.1.0", base = github.url)))
            github.answer("not a checksum")
            assertFailsWith<UpdateException.Unusable> {
                github.releases.sha256(release("v0.1.0", base = github.url))
            }
        }

    @Test
    fun downloadsTheFileAndTellsHowFarItIs() =
        runTest {
            github.answer("apk")
            val into = File(dir, "a.apk")
            var seen = 0L
            github.releases.download(release("v0.1.0", base = github.url), into) { seen = it }
            assertEquals("apk" to 3L, into.readText() to seen)
        }

    @Test
    fun plainHTTPIsRefused() =
        runTest {
            val into = File(dir, "a.apk")
            assertFailsWith<UpdateException.Unusable> {
                github.releases.download(release("v0.1.0", base = "http://example.com"), into)
            }
            assertFailsWith<UpdateException.Unusable> {
                github.releases.download(release("v0.1.0", base = "nonsense"), into)
            }
            assertFalse(into.exists())
        }

    @Test
    fun aRedirectToPlainHTTPIsRefused() =
        runTest {
            MockWebServer().use { plain ->
                plain.start()
                plain.enqueue(MockResponse(body = "apk"))
                github.server.enqueue(
                    MockResponse
                        .Builder()
                        .code(302)
                        .addHeader("Location", plain.url("/apk"))
                        .build(),
                )
                val into = File(dir, "a.apk")
                assertFailsWith<UpdateException.Unusable> {
                    github.releases.download(release("v0.1.0", base = github.url), into)
                }
                assertFalse(into.exists())
                assertNull(plain.takeRequest(100, java.util.concurrent.TimeUnit.MILLISECONDS))
            }
        }

    /** As GitHub does for every file of a release. */
    @Test
    fun aRedirectOverHTTPSIsFollowed() =
        runTest {
            val moved = {
                github.server.enqueue(
                    MockResponse
                        .Builder()
                        .code(302)
                        .addHeader("Location", github.url + "/stored")
                        .build(),
                )
            }
            moved()
            github.answer("ab".repeat(32) + "  savehalla.apk")
            assertEquals("ab".repeat(32), github.releases.sha256(release("v0.1.0", base = github.url)))
            moved()
            github.answer("apk")
            val into = File(dir, "a.apk")
            github.releases.download(release("v0.1.0", base = github.url), into)
            assertEquals("apk", into.readText())
            assertEquals(listOf(false, true, false, true), List(4) { github.server.takeRequest().target == "/stored" })
        }

    @Test
    fun aDownloadThatStopsLeavesNoFile() =
        runTest {
            github.server.enqueue(
                MockResponse
                    .Builder()
                    .body("x".repeat(500_000))
                    .onResponseBody(SocketEffect.CloseSocket())
                    .build(),
            )
            val into = File(dir, "a.apk")
            assertFailsWith<UpdateException.Unreachable> {
                github.releases.download(release("v0.1.0", 500_000, github.url), into)
            }
            assertFalse(into.exists())
        }

    @Test
    fun aBodyLargerThanTheReleaseSaysIsStopped() =
        runTest {
            github.answer("larger")
            val into = File(dir, "a.apk")
            assertFailsWith<UpdateException.Unusable> {
                github.releases.download(release("v0.1.0", 3, github.url), into)
            }
            assertFalse(into.exists())
        }

    @Test
    fun aFileThatCantBeWrittenIsToldApart() =
        runTest {
            github.answer("apk")
            assertFailsWith<UpdateException.NotWritten> {
                github.releases.download(release("v0.1.0", base = github.url), File(dir, "none/a.apk"))
            }
        }
}
