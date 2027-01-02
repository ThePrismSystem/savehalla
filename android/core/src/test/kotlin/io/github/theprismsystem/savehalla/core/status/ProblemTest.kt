package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.data.DataTrouble
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.settings.Settings
import java.io.File
import java.io.IOException
import java.security.cert.CertificateException
import kotlin.test.Test
import kotlin.test.assertEquals

class ProblemTest {
    private val settings =
        Settings(watched = setOf("a.emu"), serverUrl = "https://romm.example/", deviceId = "1", lastDeviceId = "1")

    private fun problems(
        records: SyncRecords = SyncRecords(),
        settings: Settings = this.settings,
        around: Problem.Around = Problem.Around(),
    ) = Problem.all(records, settings, around, NOW)

    @Test
    fun withoutAnythingWrongThereAreNone() = assertEquals(emptyList(), problems())

    @Test
    fun onlyEmulatorsThatAreOnHaveProblems() {
        val error = EmulatorError("No space", 1)
        val records =
            SyncRecords(
                emulatorErrors = mapOf("a.emu" to error, "b.emu" to error),
                withoutFile = mapOf("a.emu" to listOf("Daxter"), "b.emu" to listOf("Patapon")),
            )
        assertEquals(
            listOf(Problem.OfEmulator("a.emu", "No space"), Problem.NoGameFile("a.emu", listOf("Daxter"))),
            problems(records),
        )
    }

    /** The Emulators screen names them. Here they would stay for good, as no folder may have their games. */
    @Test
    fun savesOfUnknownGamesAreNoProblemAndNotInTheHeadline() {
        val names = mapOf("a.emu" to listOf("GZLE"))
        val records = SyncRecords(savesWithoutGame = names, savesOfOtherSystems = names)
        assertEquals(emptyList(), problems(records))
        assertEquals(0, StatusModel.withoutFile(records, settings.watched))
    }

    @Test
    fun aSignInThatEndsSoonIsSaid() {
        assertEquals(
            listOf(Problem.SignInEnds(NOW + DAY, hasEnded = false)),
            problems(settings = settings.copy(signInEndsAtMs = NOW + DAY)),
        )
        assertEquals(
            listOf(Problem.SignInEnds(NOW - DAY, hasEnded = true)),
            problems(settings = settings.copy(signInEndsAtMs = NOW - DAY)),
        )
        assertEquals(emptyList(), problems(settings = settings.copy(signInEndsAtMs = NOW + 30 * DAY)))
        // The headline says it once RomM no longer takes the sign-in.
        assertEquals(emptyList(), problems(settings = settings.copy(deviceId = null, signInEndsAtMs = NOW + DAY)))
    }

    @Test
    fun troubleWithTheDataFolderIsSaid() {
        val trouble = DataTrouble.NotCopied(File("/data"), isFull = true)
        assertEquals(listOf(Problem.OfData(trouble)), problems(around = Problem.Around(data = trouble)))
    }

    @Test
    fun aFailedReadOfRommsListMattersOnceTheListIsOld() {
        val blocked = RommException.Blocked()
        val at = { ms: Long -> Problem.Around(catalog = blocked, catalogMs = ms) }
        val old = NOW - 2 * DAY
        assertEquals(
            listOf(Problem.OldCatalog(old, blocked.message.orEmpty(), isAway = false)),
            problems(around = at(old)),
        )
        assertEquals(emptyList(), problems(around = at(NOW - DAY / 2)))
        assertEquals(emptyList(), problems(around = at(0)))
        assertEquals(emptyList(), problems(around = Problem.Around(catalogMs = old)))
        assertEquals(emptyList(), problems(settings = settings.copy(deviceId = null), around = at(old)))
    }

    /** For the rest, the reason itself says what to do. */
    @Test
    fun onlyARommThatIsAwayIsToBeCheckedForThat() {
        val isAway = { e: RommException ->
            val around = Problem.Around(catalog = e, catalogMs = NOW - 2 * DAY)
            (problems(around = around).single() as Problem.OldCatalog).isAway
        }
        assertEquals(true, isAway(RommException.Unreachable(IOException("timeout"))))
        assertEquals(true, isAway(RommException.Http(502, null)))
        assertEquals(false, isAway(RommException.Http(404, null)))
        assertEquals(false, isAway(RommException.Moved(null)))
        assertEquals(false, isAway(RommException.TokenUnreadable(IOException("keystore"))))
        val untrusted = IOException(CertificateException("unknown authority"))
        assertEquals(false, isAway(RommException.Unreachable(untrusted)))
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
        const val NOW = 100 * DAY
    }
}
