package io.github.theprismsystem.savehalla.core.update

import io.github.theprismsystem.savehalla.core.library.FileHasher
import kotlinx.coroutines.test.runTest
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

private const val PKG = "io.github.theprismsystem.savehalla"
private val INSTALLED = ApkFacts(PKG, 100_012, setOf("cert"))
private val NEW = ApkFacts(PKG, 100_013, setOf("cert"))

class ApkCheckTest {
    private val release = release("v0.1.0-alpha.13")

    private fun check(
        apk: ApkFacts?,
        fits: Boolean = true,
        installed: ApkFacts = INSTALLED,
        release: Release = this.release,
    ) = checkApk(fits, apk, installed, release)

    @Test
    fun theReleasesOwnApkPasses() = assertNull(check(NEW))

    @Test
    fun eachOtherApkIsRefused() {
        assertEquals(ApkProblem.CHECKSUM, check(NEW, fits = false))
        assertEquals(ApkProblem.UNREADABLE, check(null))
        assertEquals(ApkProblem.PACKAGE, check(NEW.copy(pkg = "other")))
        assertEquals(ApkProblem.CERTIFICATE, check(NEW.copy(certificates = setOf("other"))))
        assertEquals(ApkProblem.CERTIFICATE, check(NEW.copy(certificates = setOf("cert", "other"))))
        assertEquals(ApkProblem.CERTIFICATE, check(NEW.copy(certificates = emptySet())))
        assertEquals(ApkProblem.VERSION, check(NEW.copy(code = 100_014)))
    }

    @Test
    fun anInstalledAppWhoseCertificateCantBeReadRefusesAll() =
        assertEquals(
            ApkProblem.CERTIFICATE,
            check(NEW.copy(certificates = emptySet()), installed = INSTALLED.copy(certificates = emptySet())),
        )

    @Test
    fun anEqualOrLowerVersionIsRefused() {
        assertEquals(ApkProblem.VERSION, check(INSTALLED, release = release("v0.1.0-alpha.12")))
        assertEquals(ApkProblem.VERSION, check(NEW.copy(code = 100_011), release = release("v0.1.0-alpha.11")))
    }
}

class UpdateDownloadTest {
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

    private val updates get() = File(dir, "updates")
    private val release get() = release("v0.1.0-alpha.13", base = github.url)

    private fun hashOf(text: String): String =
        File(dir, "hash").run {
            writeText(text)
            FileHasher.sha256(this)
        }

    private fun download(facts: ApkFacts? = NEW) = UpdateDownload(github.releases, updates, { facts }, { INSTALLED })

    @Test
    fun aCheckedApkIsReady() =
        runTest {
            github.answer(hashOf("apk"))
            github.answer("apk")
            val apk = (download().get(release) as UpdateDownload.Result.Ready).apk
            assertEquals("apk", apk.readText())
        }

    @Test
    fun aRefusedApkIsDeleted() =
        runTest {
            github.answer(hashOf("other"))
            github.answer("apk")
            assertEquals(UpdateDownload.Result.Refused(ApkProblem.CHECKSUM), download().get(release))
            github.answer(hashOf("apk"))
            github.answer("apk")
            assertEquals(UpdateDownload.Result.Refused(ApkProblem.UNREADABLE), download(null).get(release))
            assertEquals(emptyList(), updates.listFiles().orEmpty().toList())
        }

    @Test
    fun anApkFromBeforeIsUsedOnceItPassesAgain() =
        runTest {
            repeat(2) { github.answer(hashOf("apk")) }
            updates.mkdirs()
            File(updates, "savehalla-100013.apk").writeText("apk")
            download().get(release)
            download().get(release)
            assertEquals(2, github.server.requestCount)
        }

    @Test
    fun aDamagedOneFromBeforeIsDownloadedAgainAndOlderOnesGo() =
        runTest {
            updates.mkdirs()
            File(updates, "savehalla-100013.apk").writeText("ap")
            val old = File(updates, "savehalla-100011.apk").apply { writeText("old") }
            github.answer(hashOf("apk"))
            github.answer("apk")
            assertEquals("apk", (download().get(release) as UpdateDownload.Result.Ready).apk.readText())
            assertFalse(old.exists())
            download().clear()
            assertFalse(updates.exists())
        }

    @Test
    fun withoutItsFolderNothingIsDownloaded() =
        runTest {
            updates.writeText("a file")
            github.answer(hashOf("apk"))
            assertFailsWith<UpdateException.NotWritten> { download().get(release) }
        }
}
