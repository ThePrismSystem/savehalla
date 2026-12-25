package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LibraryScannerTest {
    private val dir: File = Files.createTempDirectory("library").toFile()
    private var identifierVersion = "1"
    private val calls = mutableListOf<Pair<String, String?>>()

    /** Knows a game by the platform its file name starts with: "ps2-..." is a PS2 game. */
    private val identifier =
        object : GameIdentifier {
            override val version get() = identifierVersion

            override fun identify(
                path: String,
                platform: String?,
            ): GameIdentity? {
                calls += File(path).name to platform
                // A folder game is known by its folder's name, as its marker file has a fixed one.
                return if (File(path).name.startsWith("$platform-") || "/$platform-" in path) {
                    GameIdentity(platform!!, "ID", "ID", "ID", 0)
                } else {
                    null
                }
            }
        }

    private val definitions =
        listOf(
            definition("dolphin", mapOf("gamecube" to listOf("iso", "rvz"))),
            definition("pcsx2", mapOf("ps2" to listOf("iso", "chd"))),
            definition("duckstation", mapOf("psx" to listOf("cue", "m3u", "chd", "bin"))),
            definition("vita3k", mapOf("psvita" to listOf("vpk"))).copy(folderGames = listOf("sce_sys/param.sfo")),
        )

    private val scanner = LibraryScanner(definitions, identifier, hashLimit = LIMIT)

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun definition(
        id: String,
        extensions: Map<String, List<String>>,
    ) = EmulatorDefinition(
        id,
        id,
        listOf("pkg.$id"),
        id,
        extensions.keys.toList(),
        extensions,
        listOf("{android_data}"),
    )

    private fun file(
        path: String,
        text: String = "data",
    ): File = File(dir, path).also { it.parentFile?.mkdirs() }.also { it.writeText(text) }

    private fun scan(previous: LibraryIndex = LibraryIndex(emptyList())) = scanner.scan(listOf(dir), previous)

    private fun names(index: LibraryIndex) = index.games.map { File(it.path).name }

    @Test
    fun findsGamesByExtension() {
        val rvz = file("GameCube/gamecube-luigi.rvz")
        file("PS2/nested/ps2-ico.chd")
        val index = scan()
        assertEquals(listOf("gamecube-luigi.rvz", "ps2-ico.chd"), names(index))
        val luigi = index.games.first()
        assertEquals("gamecube", luigi.platform)
        assertEquals("gamecube", luigi.identity?.platform)
        assertEquals(4L, luigi.size)
        assertEquals(FileHasher.hash(rvz), luigi.hashes)
    }

    @Test
    fun unreadableFileIsSkipped() {
        file("gamecube-luigi.rvz")
        val locked = file("gamecube-mario.iso")
        val playlist = file("psx-ff7.m3u", "disc1.cue")
        check(locked.setReadable(false) && playlist.setReadable(false)) { "These tests don't run as root" }
        val index = scan()
        // The other games still come through; the files it can't read wait for a later scan.
        assertEquals(listOf("gamecube-luigi.rvz"), names(index))
        assertEquals(setOf(locked.path, playlist.path), index.unavailable)
    }

    @Test
    fun hashThatCantBeReadLeavesTheGameUnhashed() {
        val large = LibraryScanner(definitions, identifier, hashLimit = 0)
        val big = file("gamecube-big.iso")
        val game = large.scan(listOf(dir), LibraryIndex(emptyList())).games.single()
        check(big.setReadable(false)) { "These tests don't run as root" }
        assertEquals(null, large.ensureHashes(game).hashes)
    }

    @Test
    fun unavailableFolderKeepsItsGames() {
        val card = File(dir, "card").apply { mkdirs() }
        File(card, "gamecube-luigi.rvz").writeText("data")
        val before = scanner.scan(listOf(card), LibraryIndex(emptyList()))
        // The card is out: its games stay until it's back, and the index says which folder was missing.
        card.deleteRecursively()
        val after = scanner.scan(listOf(card), before)
        assertEquals(before.games, after.games)
        assertEquals(setOf(card.path), after.unavailable)
        assertEquals(emptySet(), before.unavailable)
    }

    @Test
    fun skipsHiddenAndUnknown() {
        file(".hidden/gamecube-a.iso")
        file(".gamecube-b.iso")
        file("notes.txt")
        file("cover.png")
        assertEquals(emptyList(), scan().games)
    }

    @Test
    fun triesPlatformsForSharedExtension() {
        file("ps2-ico.iso")
        val game = scan().games.single()
        assertEquals("ps2", game.platform)
        assertEquals(listOf<Pair<String, String?>>("ps2-ico.iso" to "gamecube", "ps2-ico.iso" to "ps2"), calls)
    }

    @Test
    fun sharedExtensionNobodyKnowsHasNoPlatform() {
        file("mystery.iso")
        val game = scan().games.single()
        assertNull(game.platform)
        assertNull(game.identity)
    }

    @Test
    fun singlePlatformExtensionKeepsItsPlatformWithoutAnId() {
        file("homebrew.rvz")
        assertEquals("gamecube", scan().games.single().platform)
    }

    @Test
    fun reusesUnchangedEntries() {
        file("gamecube-luigi.rvz")
        val first = scan()
        calls.clear()
        val second = scan(first)
        assertEquals(first, second)
        assertEquals(emptyList<Pair<String, String?>>(), calls)
    }

    @Test
    fun rescansChangedFile() {
        val rom = file("gamecube-luigi.rvz")
        val first = scan()
        rom.writeText("changed and longer")
        calls.clear()
        val second = scan(first)
        assertEquals(18L, second.games.single().size)
        assertEquals(listOf<Pair<String, String?>>("gamecube-luigi.rvz" to "gamecube"), calls)
    }

    @Test
    fun skipsHashOverLimit() {
        val big = File(dir, "gamecube-big.iso")
        RandomAccessFile(big, "rw").use { it.setLength(LIMIT + 1) }
        assertNull(scan().games.single().hashes)
    }

    @Test
    fun ensureHashesHashesOnDemand() {
        val big = File(dir, "gamecube-big.iso")
        RandomAccessFile(big, "rw").use { it.setLength(LIMIT + 1) }
        val game = scan().games.single()
        val hashed = scanner.ensureHashes(game)
        assertEquals(FileHasher.hash(big), hashed.hashes)
        assertSame(hashed, scanner.ensureHashes(hashed))
    }

    @Test
    fun cueTracksAreNotGames() {
        file(
            "FF7/psx-ff7.cue",
            "FILE \"psx-ff7 (Track 1).bin\" BINARY\n  TRACK 01 MODE2/2352\nFILE \"psx-ff7 (Track 2).bin\" BINARY\n",
        )
        file("FF7/psx-ff7 (Track 1).bin")
        file("FF7/psx-ff7 (Track 2).bin")
        assertEquals(listOf("psx-ff7.cue"), names(scan()))
    }

    @Test
    fun m3uWins() {
        file("FF7/psx-ff7.m3u", "# discs\npsx-ff7 (Disc 1).cue\n\npsx-ff7 (Disc 2).cue\n")
        file("FF7/psx-ff7 (Disc 1).cue", "FILE \"psx-ff7 (Disc 1).bin\" BINARY\n")
        file("FF7/psx-ff7 (Disc 1).bin")
        file("FF7/psx-ff7 (Disc 2).cue", "FILE \"psx-ff7 (Disc 2).bin\" BINARY\n")
        file("FF7/psx-ff7 (Disc 2).bin")
        assertEquals(listOf("psx-ff7.m3u"), names(scan()))
    }

    @Test
    fun missingFolderIsSkipped() {
        assertEquals(emptyList(), scanner.scan(listOf(File(dir, "none")), LibraryIndex(emptyList())).games)
    }

    @Test
    fun whatCantBeReadNowKeepsItsGames() {
        val rom = file("gamecube-mario.iso")
        file("PS2/ps2-ico.chd")
        val before = scan()
        val folder = File(dir, "PS2")
        rom.writeText("a newer dump")
        check(rom.setReadable(false) && folder.setReadable(false)) { "These tests don't run as root" }
        try {
            val after = scan(before)
            assertEquals(before.games, after.games)
            assertEquals(setOf(rom.path, folder.path), after.unavailable)
        } finally {
            folder.setReadable(true)
        }
    }

    @Test
    fun foldersAndroidKeepsPrivateAreNoFailure() {
        file("gamecube-luigi.rvz")
        val data = File(dir, "Android/data").apply { mkdirs() }
        check(data.setReadable(false)) { "These tests don't run as root" }
        assertEquals(emptySet(), scan().unavailable)
        data.setReadable(true)
    }

    @Test
    fun aGameWithoutAnIdIsReadAgainAndKeepsItsHashes() {
        val rom = file("mystery.iso")
        val first = scan()
        calls.clear()
        val hashed = first.copy(games = first.games.map { it.copy(hashes = FileHashes("kept", "kept", "kept")) })
        val again = scan(hashed).games.single()
        assertEquals(listOf("mystery.iso", "mystery.iso"), calls.map { it.first })
        assertEquals("kept", again.hashes?.md5)
        rom.writeText("changed since")
        assertEquals(FileHasher.hash(rom), scan(hashed).games.single().hashes)
    }

    @Test
    fun aNewerIdentifierReadsEveryGameAgain() {
        file("gamecube-luigi.rvz")
        val first = scan()
        identifierVersion = "2"
        calls.clear()
        val newer = LibraryScanner(definitions, identifier, hashLimit = LIMIT)
        assertFalse(first.games.single().identifiedBy == newer.version)
        assertTrue(first.isOlderThan(newer.version))
        // Neither a game on a card that's out nor an installed one makes every sync scan again.
        assertFalse(first.copy(unavailable = setOf(dir.path)).isOlderThan(newer.version))
        assertFalse(first.copy(unavailable = setOf(first.games.single().path)).isOlderThan(newer.version))
        assertFalse(LibraryIndex(first.games.map { it.copy(installedBy = "org.emu") }).isOlderThan(newer.version))
        val second = newer.scan(listOf(dir), first)
        assertFalse(second.isOlderThan(newer.version))
        assertEquals(1, calls.size)
        assertTrue(second.games.single().identifiedBy == newer.version)
    }

    @Test
    fun aScanCutShortGoesOnFromWhatItRead() {
        repeat(LibraryScanner.SAVE_EVERY + 1) { file("ps2-$it.chd", "game $it") }
        var saved = LibraryIndex(emptyList())
        assertFailsWith<IllegalStateException> {
            scanner.scan(listOf(dir), LibraryIndex(emptyList())) {
                saved = it
                error("stopped")
            }
        }
        assertEquals(LibraryScanner.SAVE_EVERY, saved.games.size)
        var saves = 0
        assertEquals(LibraryScanner.SAVE_EVERY + 1, scanner.scan(listOf(dir), saved) { saves++ }.games.size)
        assertEquals(0, saves)
    }

    @Test
    fun tracksWithoutQuotesAndThoseOfAPlaylistsSheetsAreNotGames() {
        file("A/a.cue", "FILE a1.bin BINARY\n  TRACK 01 MODE2/2352\n")
        file("A/a1.bin")
        file("B/b.gdi", "2\n1 0 4 2352 b1.bin 0\n2 600 0 2352 \"b 2.bin\" 0\n")
        file("B/b1.bin")
        file("B/b 2.bin")
        file("B/b.m3u", "b.gdi\n")
        file("C/c.m3u", "c.cue\n")
        file("C/c.cue", "FILE c1.bin BINARY\n")
        file("C/c1.bin")
        assertEquals(emptyList(), names(scan()).filter { it.endsWith(".bin") || it == "c.cue" })
    }

    private companion object {
        const val LIMIT = 1024L
    }

    @Test
    fun folderWithAMarkerIsOneGame() {
        val app = File(dir, "vita/psvita-PCSE00001").apply { mkdirs() }
        File(app, "sce_sys/param.sfo").apply { parentFile.mkdirs() }.writeText("sfo")
        File(app, "eboot.bin").writeText("code")
        val game = scanner.scan(listOf(dir), LibraryIndex(emptyList())).games.single()
        assertEquals(app.path, game.path)
        assertEquals("psvita", game.platform)
        assertEquals("ID", game.identity?.titleId)
        assertEquals(null, game.hashes)
        assertEquals(true, game.isFolder)
    }

    @Test
    fun filesInsideAFolderGameAreNotGamesThemselves() {
        val app = File(dir, "psvita-PCSE00002").apply { mkdirs() }
        File(app, "sce_sys/param.sfo").apply { parentFile.mkdirs() }.writeText("sfo")
        File(app, "inner.vpk").writeText("not a game")
        assertEquals(listOf(app.path), scanner.scan(listOf(dir), LibraryIndex(emptyList())).games.map { it.path })
    }

    @Test
    fun folderGameIsNeverHashed() {
        val app = File(dir, "psvita-PCSE00003").apply { mkdirs() }
        File(app, "sce_sys/param.sfo").apply { parentFile.mkdirs() }.writeText("sfo")
        val game = scanner.scan(listOf(dir), LibraryIndex(emptyList())).games.single()
        assertEquals(game, scanner.ensureHashes(game))
    }

    @Test
    fun rescanKeepsGamesInstalledInAnEmulator() {
        val installed =
            LocalGame(
                "/data/vita/ux0/app/PCSE00001",
                0,
                5,
                "psvita",
                null,
                null,
                isFolder = true,
                installedBy = "org.vita3k.emulator",
            )
        assertEquals(listOf(installed), scanner.scan(listOf(dir), LibraryIndex(listOf(installed))).games)
    }

    @Test
    fun installedGameIsIdentifiedFromItsMarker() {
        val copy = File(dir, "psvita-PCSE00001/param.sfo").apply { parentFile.mkdirs() }.apply { writeText("sfo") }
        val game =
            scanner.installedGame(
                "/data/vita/ux0/app/PCSE00001",
                9,
                "sce_sys/param.sfo",
                copy,
                "org.vita3k.emulator",
            )
        assertEquals(
            LocalGame(
                "/data/vita/ux0/app/PCSE00001",
                0,
                9,
                "psvita",
                game.identity,
                null,
                isFolder = true,
                installedBy = "org.vita3k.emulator",
                identifiedBy = scanner.version,
            ),
            game,
        )
        assertEquals("ID", game.identity?.titleId)
    }
}
