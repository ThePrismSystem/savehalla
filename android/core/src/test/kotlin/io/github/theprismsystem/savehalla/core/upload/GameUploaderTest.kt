package io.github.theprismsystem.savehalla.core.upload

import io.github.theprismsystem.savehalla.core.library.FileHashes
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommPlatform
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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

class GameUploaderTest {
    private val dir: File = Files.createTempDirectory("uploads").toFile()
    private val records = JsonFileStore(File(dir, "uploads.json"), UploadRecords.serializer()) { UploadRecords() }
    private val uploads = FakeUploads()
    private var catalog = RommCatalog(listOf(rom(1, "Known.gba", "gba", setOf(KNOWN_MD5))))
    private var answers = MatchAnswers()
    private val progress = mutableListOf<String?>()
    private val uploader =
        GameUploader(uploads, records, { catalog }, { answers }, GameReads(::opened, ::hashLate)) {
            progress +=
                it
        }

    /** Updates and DLC, as reading the file tells. */
    private val addOns = mutableSetOf<String>()

    private fun opened(game: LocalGame) =
        if (File(game.path).name in addOns) {
            game.copy(identity = GameIdentity("switch", "0100152000022000", "0100152000022000", "0100152000022800", 0))
        } else {
            game
        }

    private fun hashLate(game: LocalGame) = game.copy(hashes = FileHashes("crc", "md5-${File(game.path).name}", "sha1"))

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
        var failFor: Pair<String, Exception>? = null
        val entered = CompletableDeferred<Unit>()
        var gate: CompletableDeferred<Unit>? = null

        var platforms = listOf(RommPlatform(3, "gba", "Game Boy Advance"), RommPlatform(5, "psx", "PlayStation"))

        /** The names RomM has a file of. */
        val there = mutableSetOf<String>()

        override suspend fun platforms() = platforms

        override suspend fun uploadGame(
            upload: GameUpload,
            progress: (Long) -> Unit,
        ): Boolean {
            fail?.let { throw it }
            failFor?.let { (name, e) -> if (upload.fileName == name) throw e }
            entered.complete(Unit)
            gate?.await()
            if (upload.fileName in there) return false
            sent += "${upload.platformId} ${upload.fileName} ${upload.romId}"
            progress(upload.file.length())
            return true
        }

        override suspend fun scan(platformIds: List<Int>): Boolean {
            scans += platformIds
            scanFails?.let { throw it }
            return scanAllowed
        }
    }

    private fun run(vararg games: LocalGame) = runBlocking { uploader.run(games.toList()) }

    @Test
    fun anUpdateNoSyncHasOpenedIsNotSent() {
        val quest = game("Quest.gba", "gba")
        addOns += "Quest Update.gba"
        runBlocking { uploader.run(listOf(game("Quest Update.gba", "gba"), quest)) }
        assertEquals(listOf("3 Quest.gba null"), uploads.sent)
    }

    @Test
    fun uploadsOnlyGamesRommLacks() {
        val quest = game("Quest.gba", "gba")
        run(game("Known.gba", "gba", md5 = KNOWN_MD5), quest)
        assertEquals(listOf("3 Quest.gba null"), uploads.sent)
        assertEquals(listOf(listOf(3)), uploads.scans)
        assertEquals(listOf(quest.path, null), progress)
    }

    @Test
    fun aSmallGameGoesBeforeALargeOneIsHashed() {
        val order = mutableListOf<String>()
        val late = { game: LocalGame -> hashLate(game).also { order += "hash ${File(game.path).name}" } }
        val both =
            GameUploader(uploads, records, { catalog }, { answers }, GameReads(::opened, late)) {
                it?.let { p ->
                    order +=
                        "send ${File(p).name}"
                }
            }
        val large = game("Large.gba", "gba", text = "a large game").copy(hashes = null)
        val small = game("Small.gba", "gba", text = "small").copy(hashes = null)
        runBlocking { both.run(listOf(large, small)) }
        assertEquals(listOf("hash Small.gba", "send Small.gba", "hash Large.gba", "send Large.gba"), order)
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

    private fun noteFor(game: LocalGame) = records.read().noteFor(game.path)

    @Test
    fun aRefusedGameIsNotedAndLeftUntilItChanges() {
        val quest = game("Quest.gba", "gba")
        uploads.fail = RommException.Http(413, "too large")
        run(quest)
        assertEquals(UploadNote.Failed("RomM answered 413: too large", again = false), noteFor(quest))
        uploads.fail = null
        run(quest)
        assertEquals(emptyList(), uploads.sent)
        run(game("Quest.gba", "gba", text = "a smaller dump"))
        assertEquals(listOf("3 Quest.gba null"), uploads.sent)
        assertNull(noteFor(quest))
    }

    @Test
    fun whatMayPassIsNotedAndTriedAgain() {
        val quest = game("Quest.gba", "gba")
        uploads.fail = IOException("gone mid-read")
        run(quest)
        assertEquals(UploadNote.Failed("SaveHalla couldn't read Quest.gba", again = true), noteFor(quest))
        uploads.fail = null
        run(quest)
        assertEquals(listOf("3 Quest.gba null"), uploads.sent)
    }

    @Test
    fun aRefusedSignInStopsTheRun() {
        uploads.fail = RommException.Unauthorized()
        assertFailsWith<RommException.Unauthorized> { run(game("A.gba", "gba"), game("B.gba", "gba")) }
        assertEquals(emptyMap(), records.read().failed)
    }

    @Test
    fun aSheetWithoutItsTracksSaysSo() {
        val sheet = game("Disc.cue", "psx", text = "FILE \"Disc.bin\" BINARY\n")
        run(sheet)
        assertEquals(UploadNote.Failed("A track its disc sheet names is missing", again = true), noteFor(sheet))
    }

    @Test
    fun aPlaylistIsNotSentAndSaysSo() {
        val playlist = game("Set.m3u", "psx", text = "Disc.cue")
        run(playlist)
        assertEquals(emptyList(), uploads.sent)
        assertEquals(UploadNote.Playlist, noteFor(playlist))
        // Once RomM has the game, the next run drops the note.
        catalog = RommCatalog(catalog.roms + rom(50, "Set.m3u", "psx"))
        run(playlist)
        assertEquals(emptySet(), records.read().playlists)
    }

    @Test
    fun aTrackGoneSinceIsNotSentEmpty() {
        val track = game("Disc.bin", "psx")
        val sheet = game("Disc.cue", "psx", text = "FILE \"Disc.bin\" BINARY\n")
        run(sheet)
        File(track.path).delete()
        catalog = RommCatalog(catalog.roms + rom(50, "Disc.cue", "psx"))
        run(sheet)
        assertEquals(listOf("5 Disc.cue null"), uploads.sent)
        assertEquals(UploadNote.Failed("Disc.bin is gone", again = true), noteFor(sheet))
    }

    @Test
    fun aRefusedTrackIsNotSentAgain() {
        game("Disc.bin", "psx")
        val sheet = game("Disc.cue", "psx", text = "FILE \"Disc.bin\" BINARY\n")
        run(sheet)
        catalog = RommCatalog(catalog.roms + rom(50, "Disc.cue", "psx"))
        uploads.failFor = "Disc.bin" to RommException.Http(413, null)
        run(sheet)
        uploads.failFor = null
        run(sheet)
        assertEquals(listOf("5 Disc.cue null"), uploads.sent)
    }

    @Test
    fun aGameCutShortGoesLastNextTime() =
        runBlocking {
            val games = listOf(game("Big.gba", "gba"), game("Small.gba", "gba"))
            uploads.gate = CompletableDeferred()
            val run = launch { uploader.run(games) }
            uploads.entered.await()
            run.cancelAndJoin()
            assertEquals(setOf(games[0].path), records.read().stopped)
            uploads.gate = null
            uploads.sent.clear()
            uploader.run(games)
            assertEquals(listOf("3 Small.gba null", "3 Big.gba null"), uploads.sent)
            assertEquals(emptySet(), records.read().stopped)
        }

    private companion object {
        const val KNOWN_MD5 = "known-md5"
        const val TIMEOUT_MS = 10_000L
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
    fun sheetThatCantBeReadIsNotTakenForOneWithoutTracks() {
        assertFailsWith<IOException> { DiscFiles.of(File(dir, "Missing.cue")) }
    }

    @Test
    fun aSecondRunWhileOneIsUnderWayLeavesItToThatOne() {
        val quest = game("Quest.gba", "gba")
        val gate = CompletableDeferred<Unit>()
        uploads.gate = gate
        val other = GameUploader(uploads, records, { catalog }, { answers }, GameReads(::opened, ::hashLate)) {}
        runBlocking {
            val first = async(Dispatchers.IO) { uploader.run(listOf(quest)) }
            uploads.entered.await()
            uploads.gate = null
            val second = withTimeout(TIMEOUT_MS) { other.run(listOf(quest)) }
            gate.complete(Unit)
            assertEquals(listOf(quest.path), first.await().uploaded)
            assertEquals(emptyList(), second.uploaded)
        }
        assertEquals(listOf("3 Quest.gba null"), uploads.sent)
    }

    @Test
    fun aGameThatsGoneSinceTheScanIsNotUploaded() {
        val gone = game("Gone.gba", "gba")
        File(gone.path).delete()
        run(gone)
        assertEquals(emptyList(), uploads.sent)
        assertEquals(emptyMap(), records.read().games)
    }

    @Test
    fun aFileThatCantBeReadDoesntStopTheOthers() {
        val locked = game("Locked.gba", "gba")
        val quest = game("Quest.gba", "gba")
        uploads.failFor = "Locked.gba" to IOException("Permission denied")
        assertEquals(listOf(quest.path), run(locked, quest).uploaded)
        assertEquals(listOf("3 Quest.gba null"), uploads.sent)
    }

    @Test
    fun aGameTooLargeToHashDuringTheScanIsHashedBeforeItsUploaded() {
        val big = game("Big.gba", "gba").copy(hashes = null)
        catalog = RommCatalog(listOf(rom(9, "Renamed.gba", "gba", setOf("md5-Big.gba"))))
        run(big)
        assertEquals(emptyList(), uploads.sent)
    }

    @Test
    fun aSheetThatCantBeReadSaysSo() {
        val sheet = game("Disc.cue", "psx", text = "FILE \"Disc.bin\" BINARY\n")
        val file = File(sheet.path)
        file.delete()
        // Reading a folder fails, as a damaged card does.
        file.mkdirs()
        run(sheet)
        assertEquals(UploadNote.Failed("Its disc sheet can't be read", again = true), noteFor(sheet))
    }

    private fun disc(
        name: String = "Game",
        folder: String = "",
    ): LocalGame {
        listOf("one", "two").forEach { track ->
            File(dir, "games/$folder$name ($track).bin").also { it.parentFile.mkdirs() }.writeText(track)
        }
        val sheet = listOf("one", "two").joinToString("") { "FILE \"$name ($it).bin\" BINARY\n" }
        return game("$folder$name.cue", "psx", text = sheet)
    }

    private fun recordOf(game: LocalGame) = records.read().games.getValue(game.path)

    /** RomM makes a folder of the sheet when the first track arrives, and names it without the ending. */
    @Test
    fun aDiscCutOffBetweenItsTracksIsCompleted() {
        val cue = disc()
        run(cue)
        catalog = RommCatalog(listOf(rom(40, "Game.cue", "psx")))
        uploads.failFor = "Game (two).bin" to RommException.Unreachable(IOException("wifi"))
        assertTrue(run(cue).followUp)
        assertEquals(listOf("Game (two).bin"), recordOf(cue).rest)
        uploads.failFor = null
        catalog = RommCatalog(listOf(rom(40, "Game", "psx")))
        assertFalse(run(cue).followUp)
        assertEquals(listOf("5 Game.cue null", "5 Game (one).bin 40", "5 Game (two).bin 40"), uploads.sent)
    }

    /** Beta.1 didn't keep RomM's ID. */
    @Test
    fun aDiscLeftIncompleteByAnEarlierVersionIsCompleted() {
        val cue = disc()
        val left = UploadRecord(cue.size, cue.mtimeMs, 5, "Game.cue", listOf("Game (two).bin"))
        records.write(UploadRecords(games = mapOf(cue.path to left)))
        catalog = RommCatalog(listOf(rom(40, "Game", "psx").copy(sizes = setOf(cue.size, 900))))
        run(cue)
        assertEquals(listOf("5 Game (two).bin 40"), uploads.sent)
        // Not when that folder has another sheet.
        records.write(UploadRecords(games = mapOf(cue.path to left)))
        catalog = RommCatalog(listOf(rom(40, "Game", "psx").copy(sizes = setOf(1, 900))))
        run(cue)
        assertEquals(1, uploads.sent.size)
    }

    @Test
    fun tracksAreNotSentToAGameThatTwoFilesCanBe() {
        val (one, two) = listOf(disc(folder = "a/"), disc(folder = "b/"))
        val record = UploadRecord(one.size, one.mtimeMs, 5, "Game.cue", listOf("Game (one).bin"))
        records.write(UploadRecords(games = mapOf(one.path to record, two.path to record)))
        catalog = RommCatalog(listOf(rom(40, "Game.cue", "psx")))
        run(one, two)
        assertEquals(emptyList(), uploads.sent)
    }

    @Test
    fun aDiscThatNeverGetsOnStopsTheEarlyRuns() {
        val cue = disc()
        run(cue)
        assertEquals(listOf(true, true, true, false, false), List(5) { run(cue).followUp })
        // Once its game turns up, it goes on.
        catalog = RommCatalog(listOf(rom(40, "Game.cue", "psx")))
        uploads.failFor = "Game (one).bin" to RommException.Http(413, null)
        assertFalse(run(cue).followUp)
        uploads.failFor = null
        File(dir, "games/Game (one).bin").writeText("smaller")
        run(cue)
        assertEquals(emptyList(), recordOf(cue).rest)
        assertEquals(0, recordOf(cue).stalled)
    }

    @Test
    fun aFileRommHasUnderTheSameNameIsNotTakenForSent() {
        val eboot = game("Quest.gba", "gba")
        uploads.there += "Quest.gba"
        assertEquals(emptyList(), run(eboot).uploaded)
        assertEquals(UploadNote.Failed("RomM has another file with this name", again = true), noteFor(eboot))
        assertEquals(emptyMap(), records.read().games)
        // Once the player has removed that one, this one goes.
        uploads.there.clear()
        assertEquals(listOf(eboot.path), run(eboot).uploaded)
    }

    @Test
    fun aFileThatArrivedWithoutAnAnswerCountsAsSent() {
        val quest = game("Quest.gba", "gba")
        uploads.fail = RommException.Unreachable(SocketTimeoutException("timeout"))
        run(quest)
        uploads.fail = null
        uploads.there += "Quest.gba"
        assertEquals(listOf(quest.path), run(quest).uploaded)
        // So does one whose run ended while it was sent.
        records.write(UploadRecords(stopped = setOf(quest.path)))
        assertEquals(listOf(quest.path), run(quest).uploaded)
    }

    @Test
    fun aFirewallsRefusalIsTriedAgain() {
        val quest = game("Quest.gba", "gba")
        uploads.fail = RommException.Blocked()
        run(quest)
        assertEquals(true, (noteFor(quest) as UploadNote.Failed).again)
        uploads.fail = null
        assertEquals(listOf(quest.path), run(quest).uploaded)
    }

    @Test
    fun aGameGoesToItsSystemRatherThanAPartOfIt() {
        val dsi = RommPlatform(8, "nintendo-dsi", "Nintendo DSi")
        uploads.platforms = listOf(dsi, RommPlatform(9, "nds", "Nintendo DS"))
        run(game("Quest.nds", "nds"))
        assertEquals(listOf("9 Quest.nds null"), uploads.sent)
        uploads.platforms = listOf(dsi)
        run(game("Other.nds", "nds"))
        assertEquals("8 Other.nds null", uploads.sent.last())
    }

    /** RomM can have it under its folder's name. Sent, it would be there twice. */
    @Test
    fun aDiscRommHasTheSheetOfWaitsForTheAnswer() {
        val cue = disc(name = "disc")
        catalog = RommCatalog(listOf(rom(40, "Crazy Taxi", "psx", setOf("md5-disc.cue"))))
        run(cue)
        assertEquals(emptyList(), uploads.sent)
    }
}
