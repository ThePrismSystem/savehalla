package io.github.theprismsystem.savehalla.core.data

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.AgeNotes
import io.github.theprismsystem.savehalla.core.sync.CopyAges
import io.github.theprismsystem.savehalla.core.sync.CopyTrust
import io.github.theprismsystem.savehalla.core.sync.KeptCopy
import io.github.theprismsystem.savehalla.core.sync.SafetyCopies
import io.github.theprismsystem.savehalla.core.sync.SafetyCopy
import io.github.theprismsystem.savehalla.core.sync.SharedCopies
import io.github.theprismsystem.savehalla.core.sync.Uptime
import io.github.theprismsystem.savehalla.core.sync.safetyIn
import io.github.theprismsystem.savehalla.core.upload.UploadRecord
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DataFolderTest {
    private val dir = Files.createTempDirectory("data").toFile()
    private val privateDir = File(dir, "private").apply { mkdirs() }
    private val card = File(dir, "card").apply { mkdirs() }
    private val saves = File(dir, "saves").apply { mkdirs() }
    private var now = NOW
    private var uptime = { now }
    private var keepMs: Long? = SafetyCopies.KEEP_MS

    private val choice = JsonFileStore(File(privateDir, "choice.json"), DataChoice.serializer()) { DataChoice() }
    private val trust = JsonFileStore(File(privateDir, "trust.json"), CopyTrust.serializer()) { CopyTrust() }
    private val settings = JsonFileStore(File(privateDir, "settings.json"), Settings.serializer()) { Settings() }
    private val copies: SafetyCopies =
        SafetyCopies(
            File(privateDir, "safety"),
            { now },
            CopyAges(JsonFileStore(File(privateDir, "ages.json"), AgeNotes.serializer()) { AgeNotes() }) {
                Uptime(1, uptime())
            },
            SharedCopies({ data.current?.takeIf { data.missing == null }?.let { File(it, "safety") } }, trust),
        ) { keepMs }
    private val data: DataFolder = DataFolder(privateDir, choice, copies)

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    /** A finished copy of a save that held [text], made long enough ago to move. */
    private fun copyOf(text: String = "old"): File {
        File(saves, "GSHE.gci").writeText(text)
        return runBlocking {
            assertNotNull(copies.keep(GAME, saves.path, listOf("GSHE.gci")) { from, into -> File(from).copyTo(into) })
        }.also { File(it, "manifest.json").setLastModified(now - SafetyCopies.SETTLED_MS) }
    }

    private fun move() = copies.moveOut(emptySet())

    private fun kept(): SafetyCopy = copies.of(GAME).single()

    @Test
    fun whatChangesIsCopiedToTheFolder() {
        settings.write(Settings(deviceName = "Thor"))
        data.use(card)
        assertEquals(File(privateDir, "settings.json").readText(), File(card, "settings.json").readText())
        settings.write(Settings(deviceName = "Thor 2"))
        data.copyOut()
        assertEquals("Thor 2", data.find(card)?.deviceName)
        assertTrue(File(card, "choice.json").exists().not())
    }

    @Test
    fun aFolderInUseGetsOneOfSaveHallasOwn() {
        File(card, "notes.txt").writeText("mine")
        data.use(card)
        assertEquals(File(card, "SaveHalla"), data.current)
        // Picked again, it's the same one.
        data.use(card)
        data.use(File(card, "SaveHalla"))
        assertEquals(File(card, "SaveHalla"), data.current)
        assertNotNull(data.find(card))
        assertNull(data.find(saves))
    }

    @Test
    fun aFolderThatCannotBeOpenedChangesNothing() {
        assertFailsWith<IOException> { data.use(File(dir, "gone")) }
        assertNull(data.current)
        assertFalse(data.answered)
    }

    @Test
    fun backupsMoveOnceTheirRestoreIsDone() {
        val first = copyOf()
        data.use(card)
        assertFalse(data.moveBackups { setOf(first.path) })
        assertTrue(first.exists())
        File(first, "manifest.json").setLastModified(now)
        assertTrue(move())
        assertTrue(first.exists())
        File(first, "manifest.json").setLastModified(now - SafetyCopies.SETTLED_MS)
        assertFalse(move())
        assertFalse(first.exists())
        assertTrue(kept().shared)
        assertTrue(kept().trusted)
        assertEquals("old", File(kept().folder, "GSHE.gci").readText())
    }

    @Test
    fun whileTheFolderIsOutBackupsWait() {
        data.use(card)
        val out = File(dir, "out")
        card.renameTo(out)
        assertEquals(card, data.missing)
        val kept = copyOf()
        assertFalse(move())
        data.copyOut()
        assertFalse(card.exists())
        assertTrue(kept.exists())
        out.renameTo(card)
        assertNull(data.missing)
        move()
        assertTrue(kept().shared)
    }

    @Test
    fun aBackupAnotherAppChangedIsNotTrusted() {
        copyOf()
        data.use(card)
        move()
        val manifest = File(kept().folder, "manifest.json")
        val before = manifest.readText()
        manifest.writeText(before.replace(saves.path, "${saves.path}2"))
        assertFalse(kept().trusted)
        // Nor does it name a file outside its own folder.
        manifest.writeText(before.replace("GSHE.gci", "../GSHE.gci"))
        File(kept0(), "../GSHE.gci").writeText("old")
        assertEquals(emptyList(), copies.of(GAME))
    }

    private fun kept0() = File(card, "safety").listFiles().orEmpty().single { it.isDirectory }

    @Test
    fun aBackupIsCheckedWhereNoOtherAppCanChangeIt() {
        copyOf()
        data.use(card)
        move()
        val shown = kept()
        val inside = assertNotNull(copies.brought(shown, GAME, File(dir, "temp")))
        assertNull(copies.brought(shown, "/another", File(dir, "temp")))
        assertTrue(inside.trusted)
        assertEquals("old", File(inside.folder, "GSHE.gci").readText())
        File(shown.folder, "GSHE.gci").writeText("bad")
        assertNull(copies.brought(shown, GAME, File(dir, "temp")))
        shown.folder.deleteRecursively()
        assertNull(copies.brought(shown, GAME, File(dir, "temp")))
    }

    @Test
    fun backToPrivateBringsTheBackupsAndClearsTheFolder() {
        settings.write(Settings())
        copyOf()
        data.use(card)
        move()
        data.use(null)
        assertFalse(kept().shared)
        assertTrue(kept().trusted)
        assertEquals(emptyList(), card.list().orEmpty().toList())
        assertTrue(data.answered)
    }

    @Test
    fun anUnknownBackupStaysUntrustedWhereverItGoes() {
        copyOf()
        data.use(card)
        move()
        // As after a reset.
        trust.write(CopyTrust())
        assertFalse(kept().trusted)
        data.use(null)
        assertFalse(kept().trusted)
        val other = File(dir, "other").apply { mkdirs() }
        data.use(other)
        File(privateDir, "safety").listFiles().orEmpty().forEach { File(it, "manifest.json").setLastModified(1) }
        move()
        assertTrue(kept().shared)
        assertFalse(kept().trusted)
    }

    @Test
    fun oldBackupsGoFromBothPlacesUnlessKeptForGood() {
        copyOf()
        data.use(card)
        move()
        copyOf("newer")
        File(card, "safety/123-mine").mkdirs()
        keepMs = null
        copies.prune()
        now += SafetyCopies.KEEP_MS
        copies.prune()
        assertEquals(2, copies.of(GAME).size)
        keepMs = SafetyCopies.KEEP_MS
        copies.prune()
        assertEquals(emptyList(), copies.of(GAME))
        assertTrue(File(card, "safety/123-mine").exists())
    }

    /** The backups on the card stay there for when it is back. */
    @Test
    fun aFolderThatIsOutCanBeExchanged() {
        copyOf()
        data.use(card)
        move()
        val away = File(dir, "away")
        assertTrue(card.renameTo(away))
        val other = File(dir, "other").apply { mkdirs() }
        data.use(other)
        assertEquals(other, data.current)
        assertNull(data.missing)
        assertEquals(1, File(away, "safety").listFiles().orEmpty().size)
        assertEquals(emptyList(), copies.of(GAME))
    }

    @Test
    fun aFolderWithoutDataRestoresTheDefaults() {
        val stored = StoredData.of(card)
        assertEquals(Settings(), stored.settings)
        assertEquals(MatchAnswers(), stored.answers)
        assertEquals(SyncRecords(), stored.records)
        assertEquals(UploadRecords(), stored.uploads)
    }

    @Test
    fun withoutAFolderNoBackupMoves() {
        copyOf()
        val alone = safetyIn(File(privateDir, "safety")) { now }
        assertFalse(alone.moveOut(emptySet()))
        assertEquals(1, alone.of(GAME).size)
        assertFalse(data.moveBackups { emptySet() })
        assertFalse(kept().shared)
    }

    @Test
    fun damagedSettingsStillShowTheBackups() {
        copyOf()
        data.use(card)
        move()
        File(card, "settings.json").writeText("{ damaged")
        assertEquals(FoundData(card, null, null, 1), data.find(card))
    }

    @Test
    fun aDamagedBackupStaysWhereItIs() {
        copyOf()
        data.use(card)
        move()
        File(kept0(), "GSHE.gci").writeText("bad")
        data.use(null)
        assertTrue(kept0().exists())
        assertEquals(emptyList(), copies.of(GAME))
    }

    @Test
    fun theDataOfAnEarlierInstallIsFound() {
        settings.write(Settings(serverUrl = "https://romm.example", deviceName = "Thor"))
        copyOf()
        data.use(card)
        move()
        val fresh = File(dir, "fresh").apply { mkdirs() }
        val after =
            DataFolder(
                fresh,
                JsonFileStore(File(fresh, "choice.json"), DataChoice.serializer()) { DataChoice() },
                safetyIn(File(fresh, "safety")) { now },
            )
        assertEquals(FoundData(card, "https://romm.example", "Thor", 1), after.find(card))
        // Not restored, the settings are set aside.
        after.use(card)
        assertTrue(File(card, "settings.old.json").isFile)
        assertFalse(File(card, "settings.json").exists())
        assertEquals(1, after.find(card)?.backups)
    }

    /** The one the app may not touch after a reset: the player could have kept backups forever. */
    @Test
    fun backupsFromBeforeAResetAreNotDeleted() {
        copyOf()
        data.use(card)
        move()
        copies.prune()
        trust.write(CopyTrust())
        now += 2 * SafetyCopies.KEEP_MS
        copies.prune()
        assertEquals(1, copies.of(GAME).size)
        data.use(null)
        copies.prune()
        assertEquals(1, copies.of(GAME).size)
    }

    /** A player sets the clock months ahead for a game, in the folder of their own as well. */
    @Test
    fun aClockSetAheadDeletesNoBackupInTheFolder() {
        copyOf()
        data.use(card)
        move()
        copies.prune()
        uptime = { now - 90L * 24 * 60 * 60 * 1000 }
        now += 90L * 24 * 60 * 60 * 1000
        copies.prune()
        assertEquals(1, copies.of(GAME).size)
    }

    /** An SD card that was out for a sync has its backups for as long as before. */
    @Test
    fun aBackupOnACardThatWasOutKeepsItsAge() {
        copyOf()
        data.use(card)
        move()
        copies.prune()
        val away = File(dir, "away")
        assertTrue(card.renameTo(away))
        now += SafetyCopies.KEEP_MS
        copies.prune()
        assertTrue(away.renameTo(card))
        assertEquals(1, copies.of(GAME).size)
        copies.prune()
        assertEquals(emptyList(), copies.of(GAME))
    }

    private fun withoutSeals(copy: File) {
        val manifest = File(copy, "manifest.json")
        val made = manifest.lastModified()
        manifest.writeText("""{"game":"$GAME","root":"${saves.path}","paths":["GSHE.gci"]}""")
        manifest.setLastModified(made)
    }

    /** The first versions didn't note what a file of a backup held. */
    @Test
    fun aBackupOfTheFirstVersionsIsSealedBeforeItMoves() {
        withoutSeals(copyOf())
        data.use(card)
        assertFalse(move())
        assertTrue(kept().trusted)
        File(kept0(), "GSHE.gci").writeText("bad")
        data.use(null)
        assertTrue(kept0().exists())
    }

    @Test
    fun aBackupWithoutHashesThatIsInTheFolderAlreadyIsNotTrustedButStillGoes() {
        val seal = copyOf().also(::withoutSeals).let { KeptCopy(it).seal() }
        data.use(card)
        val there = File(card, "safety").apply { mkdirs() }
        File(privateDir, "safety").listFiles().orEmpty().forEach { it.copyRecursively(File(there, it.name)) }
        File(privateDir, "safety").deleteRecursively()
        trust.write(CopyTrust(shared = setOf(seal)))
        assertFalse(kept().trusted)
        // Nor in another place, and there it goes as well.
        data.use(null)
        assertFalse(kept().trusted)
        data.use(card)
        File(privateDir, "safety").listFiles().orEmpty().forEach { File(it, "manifest.json").setLastModified(1) }
        move()
        assertTrue(kept().shared)
        assertFalse(kept().trusted)
        data.use(null)
        copies.prune()
        now += SafetyCopies.KEEP_MS
        copies.prune()
        assertEquals(emptyList(), copies.of(GAME))
    }

    /** Another app can have changed it since it moved there. */
    @Test
    fun aBackupChangedInTheFolderStaysUntrustedOnItsWayBack() {
        copyOf()
        data.use(card)
        move()
        val manifest = File(kept0(), "manifest.json")
        manifest.writeText(manifest.readText().replace(saves.path, "/data"))
        data.use(null)
        assertFalse(kept().shared)
        assertFalse(kept().trusted)
    }

    @Test
    fun aBackupThatGoesDuringTheCheckIsNotTrusted() {
        val gone = KeptCopy(File(card, "safety/gone"))
        val shared = SharedCopies({ card }, trust)
        assertFalse(shared.trusts(gone, isShared = true))
        assertFalse(shared.trusts(gone, isShared = false))
    }

    @Test
    fun aFolderThatLostItsMarkerIsStillKnown() {
        copyOf()
        data.use(card)
        move()
        File(card, "savehalla.json").delete()
        assertEquals(card, data.missing)
        assertEquals(1, data.find(card)?.backups)
        data.use(card)
        assertEquals(card, data.current)
        assertNull(data.missing)
        assertTrue(kept().trusted)
    }

    /** Another app deleted it, but the folder opens, so its backups must not stay behind unseen. */
    @Test
    fun backupsComeAlongFromAFolderThatLostItsMarker() {
        copyOf()
        data.use(card)
        move()
        File(card, "savehalla.json").delete()
        data.use(null)
        assertFalse(kept().shared)
        assertTrue(kept().trusted)
    }

    @Test
    fun aFullCardIsToldUntilACopyWorks() {
        settings.write(Settings(deviceName = "Thor"))
        data.use(card)
        assertEquals(KeptUp.ALL, data.keepUp { emptySet() })
        assertNull(data.failure.value)
        settings.write(Settings(deviceName = "Thor 2"))
        // A folder in the way of the new file, as a card that takes no more would fail too.
        val inTheWay = File(card, "settings.json.tmp/x").apply { mkdirs() }
        assertEquals(KeptUp.NOT_NOW, data.keepUp { emptySet() })
        assertNotNull(data.failure.value)
        inTheWay.parentFile.deleteRecursively()
        assertEquals(KeptUp.ALL, data.keepUp { emptySet() })
        assertNull(data.failure.value)
        assertEquals("Thor 2", data.find(card)?.deviceName)
    }

    @Test
    fun anotherFolderEndsTheFailure() {
        settings.write(Settings(deviceName = "Thor"))
        data.use(card)
        settings.write(Settings(deviceName = "Thor 2"))
        File(card, "settings.json.tmp/x").mkdirs()
        data.keepUp { emptySet() }
        data.use(null)
        assertNull(data.failure.value)
    }

    @Test
    fun keepingUpWaitsForANewBackupAndForTheFolder() {
        data.use(card)
        val first = copyOf()
        File(first, "manifest.json").setLastModified(now)
        assertEquals(KeptUp.MORE, data.keepUp { emptySet() })
        File(first, "manifest.json").setLastModified(now - SafetyCopies.SETTLED_MS)
        assertEquals(KeptUp.ALL, data.keepUp { emptySet() })
        assertTrue(kept().shared)
        card.renameTo(File(dir, "out"))
        assertEquals(KeptUp.NOT_NOW, data.keepUp { emptySet() })
        assertNull(data.failure.value)
    }

    @Test
    fun aRestoreNamesTheFilesItCouldNotReadAndKeepsThem() {
        settings.write(Settings(deviceName = "Thor"))
        data.use(card)
        File(card, "records.json").writeText("{ damaged")
        RandomAccessFile(File(card, "answers.json"), "rw").use { it.setLength(3L * 1024 * 1024 * 1024) }
        File(privateDir, "records.json").writeText("{}")
        data.restore(card) {}
        assertEquals(listOf("answers.json", "records.json"), data.unreadable)
        assertEquals("{ damaged", File(card, "records.json.corrupt").readText())
        assertTrue(File(card, "answers.json.corrupt").isFile)
        assertEquals("{}", File(card, "records.json").readText())
        data.restore(card) {}
        assertEquals(emptyList(), data.unreadable)
    }

    @Test
    fun aHugeFileInTheFolderIsNotRead() {
        settings.write(Settings(deviceName = "Thor"))
        copyOf()
        data.use(card)
        move()
        val huge = 3L * 1024 * 1024 * 1024
        listOf(File(card, "settings.json"), File(kept0(), "manifest.json")).forEach { file ->
            RandomAccessFile(file, "rw").use { it.setLength(huge) }
        }
        assertEquals(FoundData(card, null, null, 1), data.find(card))
        assertEquals(emptyList(), copies.of(GAME))
        data.copyOut()
        assertEquals("Thor", data.find(card)?.deviceName)
    }

    @Test
    fun aRestoreCutShortIsAskedAboutAgain() {
        settings.write(Settings(serverUrl = "https://romm.example", deviceId = "d1"))
        data.use(card)
        listOf("choice.json", "settings.json").forEach { name -> File(privateDir, name).delete() }
        listOf("choice.json.bak", "settings.json.bak").forEach { name -> File(privateDir, name).delete() }
        val fresh = File(dir, "fresh").apply { mkdirs() }
        val back = JsonFileStore(File(fresh, "settings.json"), Settings.serializer()) { Settings() }
        val chosen = JsonFileStore(File(fresh, "choice.json"), DataChoice.serializer()) { DataChoice() }
        val after = DataFolder(fresh, chosen, safetyIn(File(fresh, "safety")) { now })
        assertFailsWith<IOException> {
            after.restore(card) {
                back.write(it.settings)
                throw IOException("full")
            }
        }
        assertEquals("d1", back.read().lastDeviceId)
        assertFalse(after.isSettled(back.read(), signedIn = false))
        after.restore(card) { back.write(it.settings) }
        assertTrue(after.isSettled(back.read(), signedIn = false))
        assertEquals(card, after.current)
        assertFalse(File(card, "settings.old.json").exists())
        assertEquals("https://romm.example", after.find(card)?.server)
    }

    @Test
    fun onlyANewInstallIsAsked() {
        assertFalse(data.isSettled(Settings(), signedIn = false))
        assertTrue(data.isSettled(Settings(), signedIn = true))
        assertTrue(data.isSettled(Settings(backupStarted = true), signedIn = false))
        assertTrue(data.isSettled(Settings(lastDeviceId = "d"), signedIn = false))
        data.use(null)
        assertTrue(data.isSettled(Settings(), signedIn = false))
    }

    @Test
    fun anUploadWithFilesLeftToSendIsLookedAtAgain() {
        val whole = UploadRecord(1, 2, 3, "a.iso")
        val games = mapOf("/a" to whole, "/b" to whole.copy(rest = listOf("../../secret")))
        JsonFileStore(File(card, "uploads.json"), UploadRecords.serializer()) { UploadRecords() }
            .write(UploadRecords(games))
        assertEquals(UploadRecords(mapOf("/a" to whole)), StoredData.of(card).uploads)
    }

    @Test
    fun aRestoreDropsWhatAnotherAppCouldMisuse() {
        val key = GameKey("org.a", "/g")
        val record = GameRecord(7, contentHash = "h", uploadedAtMs = 5, syncedSaveAt = "t", saveFolders = setOf("/x"))
        val from = File(dir, "from").apply { mkdirs() }
        JsonFileStore(File(from, "settings.json"), Settings.serializer()) { Settings() }.write(
            Settings(
                serverUrl = "https://romm.example",
                deviceId = "d1",
                installId = "i",
                backupStarted = true,
                scopes = setOf("x"),
                starter = "su",
                keepVersions = 999,
                gameFolders = listOf("/storage/A/roms", "/data/data/x", "/storage/../data"),
                watched = setOf("org.a"),
                profiles = mapOf("org.a" to "p1", "org.b" to "../x"),
            ),
        )
        JsonFileStore(File(from, "records.json"), SyncRecords.serializer()) { SyncRecords() }.write(
            SyncRecords(
                mapOf(key to record),
                pendingPutBacks = mapOf(key to "/data/x"),
                saveRoots =
                    mapOf(
                        "org.a" to "/",
                    ),
            ),
        )
        JsonFileStore(File(from, "answers.json"), MatchAnswers.serializer()) { MatchAnswers() }
            .write(MatchAnswers(mapOf("/g" to 7)))
        File(from, "uploads.json").writeText("{ damaged")
        val stored = StoredData.of(from)
        assertNull(stored.settings.deviceId)
        assertEquals("d1", stored.settings.lastDeviceId)
        assertEquals("i", stored.settings.installId)
        assertFalse(stored.settings.backupStarted)
        assertNull(stored.settings.starter)
        assertEquals(10, stored.settings.keepVersions)
        assertEquals(listOf("/storage/A/roms"), stored.settings.gameFolders)
        assertEquals(mapOf("org.a" to "p1"), stored.settings.profiles)
        assertEquals(SyncRecords(mapOf(key to GameRecord(7, uploadedAtMs = 5, pkg = "org.a"))), stored.records)
        assertEquals(7, stored.answers.byPath["/g"])
        assertEquals(emptyMap(), stored.uploads.games)
        assertEquals(Settings(), StoredData.of(File(dir, "none")).settings)
    }

    private companion object {
        const val NOW = 1_790_000_000_000L
        const val GAME = "/games/Wario.iso"
    }
}
