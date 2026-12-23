package io.github.theprismsystem.savehalla.core.upload

import io.github.theprismsystem.savehalla.core.library.FileHashes
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommPlatform
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GameUploaderTest {
    private val dir: File = Files.createTempDirectory("uploads").toFile()
    private val records = JsonFileStore(File(dir, "uploads.json"), UploadRecords.serializer()) { UploadRecords() }
    private val uploads = FakeUploads()
    private var catalog = RommCatalog(listOf(rom(1, "Known.gba", "gba", setOf(KNOWN_MD5))))
    private var answers = MatchAnswers()
    private val progress = mutableListOf<String?>()
    private val uploader = GameUploader(uploads, records, { catalog }, { answers }) { progress += it }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun rom(
        id: Int,
        fsName: String,
        platform: String,
        hashes: Set<String> = emptySet(),
    ) = CatalogRom(id, fsName.substringBeforeLast('.'), fsName, platform, null, emptyList(), null, hashes)

    private fun game(
        name: String,
        platform: String,
        md5: String = "md5-$name",
        text: String = "game $name",
    ): LocalGame {
        val file = File(dir, "games/$name").also { it.parentFile.mkdirs() }.apply { writeText(text) }
        return LocalGame(file.path, file.length(), 1_000, platform, null, FileHashes("crc", md5, "sha1-$name"))
    }

    private inner class FakeUploads : GameUploads {
        val sent = mutableListOf<String>()
        val scans = mutableListOf<List<Int>>()
        var scanAllowed = true
        var scanFails: Exception? = null
        var fail: Exception? = null

        override suspend fun platforms() =
            listOf(RommPlatform(3, "gba", "Game Boy Advance"), RommPlatform(5, "psx", "PlayStation"))

        override suspend fun uploadGame(
            upload: GameUpload,
            progress: (Long) -> Unit,
        ) {
            fail?.let { throw it }
            sent += "${upload.platformId} ${upload.fileName} ${upload.romId}"
            progress(upload.file.length())
        }

        override suspend fun scan(platformIds: List<Int>): Boolean {
            scans += platformIds
            scanFails?.let { throw it }
            return scanAllowed
        }
    }

    private fun run(vararg games: LocalGame) = runBlocking { uploader.run(games.toList()) }

    @Test
    fun uploadsOnlyGamesRommLacks() {
        val quest = game("Quest.gba", "gba")
        run(game("Known.gba", "gba", md5 = KNOWN_MD5), quest)
        assertEquals(listOf("3 Quest.gba null"), uploads.sent)
        assertEquals(listOf(listOf(3)), uploads.scans)
        assertEquals(listOf(quest.path, null), progress)
    }

    @Test
    fun skipsPlatformsRommDoesNotHave() {
        val disc = game("Disc.iso", "ps2")
        run(disc)
        assertEquals(emptyList(), uploads.sent)
        assertEquals(mapOf(disc.path to "ps2"), records.read().noPlatform)
    }

    @Test
    fun gameOnAnAliasedPlatformGoesToRommsPlatform() {
        run(game("Disc.chd", "ps"))
        assertEquals(listOf("5 Disc.chd null"), uploads.sent)
    }

    @Test
    fun uploadedGameIsNotSentTwice() {
        val quest = game("Quest.gba", "gba")
        run(quest)
        run(quest)
        assertEquals(listOf("3 Quest.gba null"), uploads.sent)
    }

    @Test
    fun failedUploadIsTriedAgainNextTime() {
        val quest = game("Quest.gba", "gba")
        uploads.fail = RommException.Unreachable(IOException("down"))
        val first = run(quest)
        assertEquals(emptyList(), first.uploaded)
        uploads.fail = null
        run(quest)
        assertEquals(listOf("3 Quest.gba null"), uploads.sent)
    }

    @Test
    fun scanRommCantRunLeavesTheGameWaitingForRommsOwnScan() {
        val quest = game("Quest.gba", "gba")
        uploads.scanFails = RommException.Http(503, "no task worker")
        val summary = run(quest)
        assertEquals(listOf(quest.path), summary.uploaded)
        assertTrue(
            records
                .read()
                .games
                .getValue(quest.path)
                .waitingForScan,
        )
        assertFalse(summary.followUp)
    }

    @Test
    fun scanRefusedStillCountsTheUpload() {
        val quest = game("Quest.gba", "gba")
        uploads.scanAllowed = false
        val summary = run(quest)
        assertEquals(listOf(quest.path), summary.uploaded)
        assertTrue(
            records
                .read()
                .games
                .getValue(quest.path)
                .waitingForScan,
        )
        assertFalse(summary.followUp)
    }

    @Test
    fun scannedUploadIsLookedForAgainSoon() {
        val summary = run(game("Quest.gba", "gba"))
        assertTrue(summary.followUp)
        assertFalse(
            records
                .read()
                .games.values
                .single()
                .waitingForScan,
        )
    }

    @Test
    fun gameRommNowHasIsNoLongerWaitingForAScan() {
        val quest = game("Quest.gba", "gba")
        uploads.scanAllowed = false
        run(quest)
        catalog = RommCatalog(catalog.roms + rom(41, "Quest.gba", "gba", setOf("md5-Quest.gba")))
        run(quest)
        assertFalse(
            records
                .read()
                .games
                .getValue(quest.path)
                .waitingForScan,
        )
    }

    @Test
    fun gameThePlayerSaidRommLacksIsNotUploaded() {
        val quest = game("Quest.gba", "gba")
        answers = answers.with(quest.path, null)
        run(quest)
        assertEquals(emptyList(), uploads.sent)
    }

    @Test
    fun folderAndInstalledGamesAreNotUploaded() {
        val folder = game("App", "psvita").copy(isFolder = true)
        val installed = game("Installed.gba", "gba").copy(installedBy = "com.retroarch")
        run(folder, installed)
        assertEquals(emptyList(), uploads.sent)
    }

    @Test
    fun cueSendsItsTracksOnceRommHasTheGame() {
        File(dir, "games/Game (Track 1).bin").also { it.parentFile.mkdirs() }.writeText("track 1")
        File(dir, "games/Game (Track 2).bin").writeText("track 2")
        val cue =
            game(
                "Game.cue",
                "psx",
                text =
                    "FILE \"Game (Track 1).bin\" BINARY\n  TRACK 01 MODE2/2352\n" +
                        "FILE \"Game (Track 2).bin\" BINARY\n  TRACK 02 AUDIO\n",
            )
        assertTrue(run(cue).followUp)
        assertEquals(listOf("5 Game.cue null"), uploads.sent)
        catalog = RommCatalog(catalog.roms + rom(40, "Game.cue", "psx"))
        assertFalse(run(cue).followUp)
        assertEquals(listOf("5 Game.cue null", "5 Game (Track 1).bin 40", "5 Game (Track 2).bin 40"), uploads.sent)
        assertEquals(
            emptyList(),
            records
                .read()
                .games
                .getValue(cue.path)
                .rest,
        )
    }

    @Test
    fun cueWithAMissingTrackIsNotUploaded() {
        val cue = game("Broken.cue", "psx", text = "FILE \"Broken (Track 1).bin\" BINARY\n")
        run(cue)
        assertEquals(emptyList(), uploads.sent)
    }

    @Test
    fun multiDiscPlaylistIsNotUploaded() {
        run(game("Saga.m3u", "psx", text = "Saga (Disc 1).cue\n"))
        assertEquals(emptyList(), uploads.sent)
    }

    private companion object {
        const val KNOWN_MD5 = "known-md5"
    }

    @Test
    fun gdiSendsItsTracksOnceRommHasTheGame() {
        val sheet =
            File(
                dir,
                "Disc.gdi",
            ).apply { writeText("2\n1 0 4 2352 \"track01.bin\" 0\n2 756 0 2352 track02.raw 0\n") }
        File(dir, "track01.bin").writeText("one")
        File(dir, "track02.raw").writeText("two")
        assertEquals(listOf(sheet, File(dir, "track01.bin"), File(dir, "track02.raw")), DiscFiles.of(sheet))
    }

    @Test
    fun gdiWithAMissingTrackIsNotUploaded() {
        val sheet = File(dir, "Lost.gdi").apply { writeText("1\n1 0 4 2352 track01.bin 0\n") }
        assertEquals(null, DiscFiles.of(sheet))
    }

    @Test
    fun sheetThatCantBeReadIsNotUploaded() = assertEquals(null, DiscFiles.of(File(dir, "Missing.cue")))
}
