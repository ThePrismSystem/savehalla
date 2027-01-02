package io.github.theprismsystem.savehalla.core.update

import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdaterTest {
    @get:Rule
    val temp = TemporaryFolder()
    private lateinit var github: FakeGitHub
    private val installed = AppVersion("0.1.0-alpha.12", 100_012)
    private val store by lazy {
        JsonFileStore(File(temp.root, "updates.json"), UpdateState.serializer()) { UpdateState() }
    }
    private val updates by lazy { File(temp.root, "apks") }
    private var facts = ApkFacts("own", 100_013, setOf("cert"))
    private val asked = mutableListOf<Boolean>()
    private var answer = InstallResult.INSTALLED
    private var waits = false
    private var looksLeft = 0

    @Before
    fun start() {
        github = FakeGitHub()
    }

    @After
    fun stop() = github.close()

    private val updater by lazy {
        Updater(
            store,
            github.releases,
            UpdateDownload(github.releases, updates, { facts }) { ApkFacts("own", 100_012, setOf("cert")) },
            object : UpdateInstaller {
                override suspend fun install(
                    apk: File,
                    mayAsk: Boolean,
                ): InstallResult {
                    assertTrue(store.read().installing != null, "noted before Android ends the app")
                    asked += mayAsk
                    if (waits) awaitCancellation()
                    return answer
                }

                override fun isInstalling(): Boolean {
                    if (looksLeft > 0) assertTrue(store.read().installing != null, "forgotten while Android installs")
                    return looksLeft-- > 0
                }
            },
            installed,
        ) { 7 }
    }

    private val next get() = release("v0.1.0-alpha.13", base = github.url)

    private fun offer(vararg releases: Release = arrayOf(next)) = store.write(UpdateState(newer = releases.toList()))

    private fun apk(content: String = "apk") {
        val hash =
            File(temp.root, "hash").run {
                writeText("apk")
                FileHasher.sha256(this)
            }
        github.answer(hash)
        github.answer(content)
    }

    private suspend fun install(automatic: Boolean = false) = updater.install(automatic) { it() }

    @Test
    fun aCheckNotesTheNewVersions() =
        runTest {
            val file = """"browser_download_url":"https://e.com/a","size":3"""
            val name = "savehalla-0.1.0-alpha.13.apk"
            github.answer(
                """[{"tag_name":"v0.1.0-alpha.13","assets":[{"name":"$name",$file},{"name":"$name.sha256",$file}]}]""",
            )
            updater.check()
            val state = updater.read()
            assertEquals(listOf(100_013L) to 7L, state.newer.map { it.code } to state.checkedAtMs)
            assertNull(updater.step.value)
        }

    @Test
    fun aFailedCheckKeepsTheKnownVersion() =
        runTest {
            offer()
            github.answer("", 403)
            updater.check()
            assertEquals(UpdateState(newer = listOf(next), problem = UpdateProblem.BUSY), updater.read())
        }

    @Test
    fun aCheckedUpdateGoesToAndroid() =
        runTest {
            offer()
            apk()
            assertEquals(InstallResult.INSTALLED, install())
            assertEquals(Installing("0.1.0-alpha.12", listOf(next), automatic = false), updater.read().installing)
            assertEquals(listOf(true), asked)
        }

    @Test
    fun anAutomaticUpdateNeverHasAndroidAsk() =
        runTest {
            offer()
            apk()
            answer = InstallResult.NEEDS_PLAYER
            assertEquals(InstallResult.NEEDS_PLAYER, install(automatic = true))
            assertEquals(listOf(false), asked)
            assertEquals(UpdateState(newer = listOf(next), asksFor = 100_013), updater.read())
            assertNull(install(automatic = true))
            assertEquals(2, github.server.requestCount)
        }

    @Test
    fun anInstallThatFailsSaysSoAndACancelledOneDoesNot() =
        runTest {
            offer()
            apk()
            answer = InstallResult.FAILED
            install()
            assertEquals(UpdateProblem.NOT_INSTALLED, updater.read().problem)
            apk()
            answer = InstallResult.CANCELLED
            install()
            assertNull(updater.read().problem)
        }

    @Test
    fun aRefusedVersionWaitsForThePlayer() =
        runTest {
            offer()
            apk("bad")
            assertNull(install(automatic = true))
            assertEquals(UpdateProblem.CHECKSUM, updater.read().problem)
            assertNull(install(automatic = true))
            assertEquals(2, github.server.requestCount)
            apk()
            assertEquals(InstallResult.INSTALLED, install())
        }

    @Test
    fun anApkOfAnotherSignerIsNotOurs() =
        runTest {
            offer()
            apk()
            facts = facts.copy(certificates = setOf("other"))
            install()
            assertEquals(UpdateProblem.NOT_OURS, updater.read().problem)
            assertTrue(asked.isEmpty())
        }

    @Test
    fun aGameThatStartsDuringTheDownloadHoldsTheInstall() =
        runTest {
            offer()
            apk()
            assertNull(updater.install(true) { null })
            assertTrue(asked.isEmpty())
            assertEquals(UpdateState(newer = listOf(next)), updater.read())
        }

    @Test
    fun anUpdateByHandSaysThatSaveHallaIsBusy() =
        runTest {
            offer()
            apk()
            assertNull(updater.install(false) { null })
            assertEquals(UpdateProblem.WORKING, updater.read().problem)
        }

    @Test
    fun aQuestionWithoutAnAnswerEnds() =
        runTest {
            offer()
            apk()
            waits = true
            assertEquals(InstallResult.FAILED, install())
            assertNull(updater.read().installing)
            assertNull(updater.step.value)
        }

    @Test
    fun anUpdateThatAndroidStillInstallsIsWaitedFor() =
        runTest {
            offer()
            apk()
            waits = true
            looksLeft = 3
            assertEquals(InstallResult.FAILED, install())
            assertEquals(-1, looksLeft)
            assertNull(updater.read().installing)
        }

    @Test
    fun anInstallThatIsCancelledIsNotTakenForDone() =
        runTest {
            offer()
            apk()
            waits = true
            val job = launch { install() }
            while (updater.read().installing == null) delay(1)
            job.cancelAndJoin()
            assertNull(updater.read().installing)
            assertNull(updater.step.value)
        }

    @Test
    fun aScreenThatOpensDuringAnInstallLeavesItAlone() =
        runTest {
            offer()
            apk()
            updater.install(true) { handOver ->
                handOver().also {
                    updater.started()
                    assertTrue(updates.exists())
                }
            }
            assertTrue(updater.read().installing != null)
        }

    @Test
    fun aSecondInstallDoesNothing() =
        runTest {
            offer()
            apk()
            updater.install(false) { handOver ->
                assertNull(install())
                handOver()
            }
            assertEquals(1, asked.size)
        }

    @Test
    fun anAutomaticUpdateThatFailsWaitsForThePlayer() =
        runTest {
            offer()
            apk()
            answer = InstallResult.FAILED
            install(automatic = true)
            assertTrue(updater.read().waitsForPlayer)
        }

    @Test
    fun aCheckKeepsWhatWentWrongWithTheSameVersion() =
        runTest {
            val file = """"browser_download_url":"https://e.com/a","size":3"""
            val name = "savehalla-0.1.0-alpha.13.apk"
            val list =
                """[{"tag_name":"v0.1.0-alpha.13","assets":[{"name":"$name",$file},{"name":"$name.sha256",$file}]}]"""
            store.write(UpdateState(newer = listOf(next), problem = UpdateProblem.NOT_OURS))
            github.answer(list)
            updater.check()
            assertEquals(UpdateProblem.NOT_OURS, updater.read().problem)
            store.write(UpdateState(newer = listOf(next), problem = UpdateProblem.BUSY))
            github.answer(list)
            updater.check()
            assertNull(updater.read().problem)
            store.write(UpdateState(problem = UpdateProblem.NOT_OURS))
            github.answer(list)
            updater.check()
            assertNull(updater.read().problem)
        }

    @Test
    fun withoutANewVersionThereIsNothingToInstall() = runTest { assertNull(install()) }

    @Test
    fun everyProblemOfADownloadIsTold() {
        val cause = java.io.IOException()
        assertEquals(
            listOf(UpdateProblem.UNREACHABLE, UpdateProblem.UNUSABLE, UpdateProblem.NOT_WRITTEN),
            listOf(UpdateException.Unreachable(cause), UpdateException.Unusable(""), UpdateException.NotWritten(cause))
                .map(UpdateProblem::of),
        )
    }

    @Test
    fun theStartAfterAnUpdateSettlesIt() {
        updates.mkdirs()
        val from = Installing("0.1.0-alpha.11", listOf(release("v0.1.0-alpha.12")), automatic = true)
        store.write(UpdateState(installing = from))
        updater.started()
        assertEquals("0.1.0-alpha.11", updater.read().whatsNew?.from)
        assertFalse(updates.exists())
        updater.seen()
        assertNull(updater.read().whatsNew)
    }

    @Test
    fun aStartWithoutAnUpdateKeepsTheDownload() {
        updates.mkdirs()
        store.write(UpdateState(newer = listOf(release("v0.1.0-alpha.12"), next)))
        updater.started()
        assertEquals(listOf(next), updater.read().newer)
        assertTrue(updates.exists())
    }
}
