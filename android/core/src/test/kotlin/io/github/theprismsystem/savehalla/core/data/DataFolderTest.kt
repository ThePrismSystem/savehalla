package io.github.theprismsystem.savehalla.core.data

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.CopyTrust
import io.github.theprismsystem.savehalla.core.sync.SafetyCopies
import io.github.theprismsystem.savehalla.core.sync.SafetyCopy
import io.github.theprismsystem.savehalla.core.sync.SharedCopies
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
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
    private var keepMs: Long? = SafetyCopies.KEEP_MS

    private val choice = JsonFileStore(File(privateDir, "choice.json"), DataChoice.serializer()) { DataChoice() }
    private val trust = JsonFileStore(File(privateDir, "trust.json"), CopyTrust.serializer()) { CopyTrust() }
    private val settings = JsonFileStore(File(privateDir, "settings.json"), Settings.serializer()) { Settings() }
    private val copies: SafetyCopies =
        SafetyCopies(
            File(privateDir, "safety"),
            { now },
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
        assertFalse(data.moveBackups(setOf(first.path)))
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
        val inside = assertNotNull(copies.brought(shown, File(dir, "temp")))
        assertTrue(inside.trusted)
        assertEquals("old", File(inside.folder, "GSHE.gci").readText())
        File(shown.folder, "GSHE.gci").writeText("bad")
        assertNull(copies.brought(shown, File(dir, "temp")))
        shown.folder.deleteRecursively()
        assertNull(copies.brought(shown, File(dir, "temp")))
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
        now += SafetyCopies.KEEP_MS
        keepMs = null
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
        val alone = SafetyCopies(File(privateDir, "safety"), { now })
        assertFalse(alone.moveOut(emptySet()))
        assertEquals(1, alone.of(GAME).size)
        assertFalse(data.moveBackups(emptySet()))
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
                SafetyCopies(File(fresh, "safety"), { now }),
            )
        assertEquals(FoundData(card, "https://romm.example", "Thor", 1), after.find(card))
        // Not restored, the settings are set aside.
        after.use(card)
        assertTrue(File(card, "settings.old.json").isFile)
        assertFalse(File(card, "settings.json").exists())
        assertEquals(1, after.find(card)?.backups)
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
