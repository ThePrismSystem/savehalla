package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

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

    /** Fails as sigil does on a file it can't read. */
    private val failingIdentifier =
        object : GameIdentifier by identifier {
            override fun identify(
                path: String,
                platform: String?,
            ): GameIdentity? = throw IOException("IO")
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

    @Test
    fun aScanTellsHowFarItIs() {
        val seen = mutableListOf<ScanProgress?>()
        val library = Files.createTempDirectory("progress").toFile()
        listOf("a.iso", "b.iso", "notes.txt").forEach { File(library, it).writeText(it) }
        File(library, "game/sce_sys").mkdirs()
        File(library, "game/sce_sys/param.sfo").writeText("sfo")
        LibraryScanner(definitions, identifier, onProgress = seen::add).scan(listOf(library), LibraryIndex(emptyList()))
        library.deleteRecursively()
        // Three files to look at, then two games and a folder that is one to read.
        val looked = List(3) { ScanProgress(it, 3, reading = false) }
        assertEquals(looked + List(3) { ScanProgress(it, 3, reading = true) } + null, seen)
        val parts = seen.filterNotNull().map { it.fraction }
        assertEquals(parts.sorted(), parts)
        assertEquals(1f, ScanProgress(0, 0, reading = true).fraction)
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

    /** The games of a scan, each opened as a sync does for one with a save. */
    private fun opened() = scan().games.map(scanner.reader::open)

    private fun openedIndex() = scan().let { it.copy(games = it.games.map(scanner.reader::open)) }

    private fun names(index: LibraryIndex) = index.games.map { File(it.path).name }

    @Test
    fun findsGamesByExtension() {
        val rvz = file("GameCube/gamecube-luigi.rvz")
        file("PS2/nested/ps2-ico.chd")
        val index = scan()
        assertEquals(listOf("gamecube-luigi.rvz", "ps2-ico.chd"), names(index))
        assertEquals(emptyList<Pair<String, String?>>(), calls)
        assertEquals(LocalGame(rvz.path, 4, rvz.lastModified(), "gamecube", null, null), index.games.first())
        val luigi = scanner.reader.open(index.games.first())
        assertEquals("gamecube", luigi.platform)
        assertEquals("gamecube", luigi.identity?.platform)
        assertEquals(4L, luigi.size)
        assertEquals(FileHasher.hash(rvz), luigi.hashes)
    }

    @Test
    fun aFileThatCantBeReadStaysUnopened() {
        val locked = file("gamecube-mario.iso")
        val playlist = file("psx-ff7.m3u", "disc1.cue")
        check(locked.setReadable(false) && playlist.setReadable(false)) { "These tests don't run as root" }
        val index = scan()
        assertEquals(setOf(playlist.path), index.unavailable)
        val mario = index.games.single { it.path == locked.path }
        // Without a version noted, the next sync that needs it tries again.
        assertEquals(mario, LibraryScanner(definitions, failingIdentifier, hashLimit = LIMIT).reader.open(mario))
    }

    @Test
    fun hashThatCantBeReadLeavesTheGameUnhashed() {
        val large = LibraryScanner(definitions, identifier, hashLimit = 0)
        val big = file("gamecube-big.iso")
        val game = large.scan(listOf(dir), LibraryIndex(emptyList())).games.single()
        check(big.setReadable(false)) { "These tests don't run as root" }
        assertEquals(null, large.reader.ensureHashes(game).hashes)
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
        assertNull(scan().games.single().platform)
        val game = opened().single()
        assertEquals("ps2", game.platform)
        assertEquals(listOf<Pair<String, String?>>("ps2-ico.iso" to "gamecube", "ps2-ico.iso" to "ps2"), calls)
    }

    @Test
    fun sharedExtensionNobodyKnowsHasNoPlatform() {
        file("mystery.iso")
        val game = opened().single()
        assertNull(game.platform)
        assertNull(game.identity)
    }

    @Test
    fun singlePlatformExtensionKeepsItsPlatformWithoutAnId() {
        file("homebrew.rvz")
        assertEquals("gamecube", scan().games.single().platform)
        assertEquals("gamecube", opened().single().platform)
    }

    @Test
    fun whatWasReadOfAnUnchangedFileIsKept() {
        file("gamecube-luigi.rvz")
        val first = openedIndex()
        calls.clear()
        val second = scan(first)
        assertEquals(first, second)
        assertEquals(first.games, second.games.map(scanner.reader::open))
        assertEquals(emptyList<Pair<String, String?>>(), calls)
    }

    @Test
    fun aChangedFileIsUnopenedAgain() {
        val rom = file("gamecube-luigi.rvz")
        val first = openedIndex()
        rom.writeText("changed and longer")
        val second = scan(first).games.single()
        assertEquals(LocalGame(rom.path, 18, rom.lastModified(), "gamecube", null, null), second)
    }

    @Test
    fun skipsHashOverLimit() {
        val big = File(dir, "gamecube-big.iso")
        RandomAccessFile(big, "rw").use { it.setLength(LIMIT + 1) }
        val game = opened().single()
        assertNull(game.hashes)
        assertEquals("ID", game.identity?.titleId)
    }

    @Test
    fun ensureHashesHashesOnDemand() {
        val big = File(dir, "gamecube-big.iso")
        RandomAccessFile(big, "rw").use { it.setLength(LIMIT + 1) }
        val game = scan().games.single()
        val hashed = scanner.reader.ensureHashes(game)
        assertEquals(FileHasher.hash(big), hashed.hashes)
        assertSame(hashed, scanner.reader.ensureHashes(hashed))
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
    fun whatCantBeListedNowKeepsItsGames() {
        file("PS2/ps2-ico.chd")
        val before = scan()
        val folder = File(dir, "PS2")
        check(folder.setReadable(false)) { "These tests don't run as root" }
        try {
            val after = scan(before)
            assertEquals(before.games, after.games)
            assertEquals(setOf(folder.path), after.unavailable)
        } finally {
            folder.setReadable(true)
        }
    }

    @Test
    fun theGamesStayWithoutFileAccess() {
        file("PS2/ps2-ico.chd")
        val before = scan()
        // Android still lists the folder, without the games of other apps.
        File(dir, "PS2/ps2-ico.chd").delete()
        val after =
            LibraryScanner(definitions, identifier, hashLimit = LIMIT, filesAccess = { false })
                .scan(listOf(dir), before)
        assertEquals(before.games, after.games)
        assertEquals(setOf(dir.path), after.unavailable)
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
    fun aGameWithoutAnIdIsReadAgainAfterAScanAndKeepsItsHashes() {
        val rom = file("mystery.iso")
        val first = openedIndex()
        calls.clear()
        assertEquals(first.games.single(), scanner.reader.open(first.games.single()))
        assertEquals(emptyList<Pair<String, String?>>(), calls)
        val hashed = first.copy(games = first.games.map { it.copy(hashes = FileHashes("kept", "kept", "kept")) })
        val again = scanner.reader.open(scan(hashed).games.single())
        assertEquals(listOf("mystery.iso", "mystery.iso"), calls.map { it.first })
        assertEquals("kept", again.hashes?.md5)
        rom.writeText("changed since")
        assertEquals(FileHasher.hash(rom), scanner.reader.open(scan(hashed).games.single()).hashes)
    }

    @Test
    fun aNewerIdentifierReadsAGameAgain() {
        file("gamecube-luigi.rvz")
        val first = openedIndex()
        identifierVersion = "2"
        calls.clear()
        val newer = LibraryScanner(definitions, identifier, hashLimit = LIMIT)
        assertNotEquals(first.listedBy, newer.version)
        val second = newer.scan(listOf(dir), first)
        assertEquals(newer.version, second.listedBy)
        // What the older one read counts until a save needs the game.
        assertEquals(first.games, second.games)
        assertEquals(0, calls.size)
        assertEquals(newer.version, newer.reader.open(second.games.single()).identifiedBy)
        assertEquals(1, calls.size)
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

    @Test
    fun aBinFileIsAGameOnlyWhenItHoldsADisc() {
        file("cache/shaders.bin")
        val disc = file("psx-ridge.bin")
        disc.writeBytes(ByteArray(40_000).also { "CD001".toByteArray().copyInto(it, 0x8001) })
        val before = scan()
        assertEquals(listOf("psx-ridge.bin"), names(before))
        // One listed before SaveHalla looked inside goes too, unless its ID was read.
        val stale =
            LocalGame(
                File(dir, "cache/shaders.bin").path,
                4,
                File(dir, "cache/shaders.bin").lastModified(),
                "psx",
                null,
                null,
            )
        assertEquals(listOf("psx-ridge.bin"), names(scan(before.with(listOf(stale)))))
        val known = stale.copy(identity = GameIdentity("psx", "ID", "ID", "ID", 0), identifiedBy = scanner.version)
        assertEquals(listOf("shaders.bin", "psx-ridge.bin"), names(scan(before.with(listOf(known)))))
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
        assertEquals(game, scanner.reader.ensureHashes(game))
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

    @Test
    fun foldersOfArtworkAndFirmwareAreNotLookedThrough() {
        file("cocoon/downloaded_media/ps2-cover.iso")
        file("ps3/dev_flash/ps2-module.iso")
        file("ps2/ps2-quest.iso")
        assertEquals(listOf("ps2-quest.iso"), names(scan()))
    }
}
