package io.github.theprismsystem.savehalla.core.games

import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.retroarch.CoreChoice
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.share.Member
import io.github.theprismsystem.savehalla.core.share.Parted
import io.github.theprismsystem.savehalla.core.share.ShareRecords
import io.github.theprismsystem.savehalla.core.share.SharedSave
import io.github.theprismsystem.savehalla.core.status.StatusRows
import io.github.theprismsystem.savehalla.core.upload.UploadFailure
import io.github.theprismsystem.savehalla.core.upload.UploadNote
import io.github.theprismsystem.savehalla.core.upload.UploadRecord
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class GameListTest {
    private fun rom(
        id: Int,
        name: String?,
    ) = CatalogRom(id, name, "file$id.iso", "ngc", null, emptyList(), null, emptySet())

    private fun game(
        path: String,
        platform: String,
    ) = LocalGame(path, 1, 1, platform, null, null)

    private val games =
        listOf(
            game("/g/zelda.iso", "gamecube"),
            game("/g/xd.iso", "gamecube"),
            game("/p/crisis.cso", "psp"),
            game("/g/homebrew.dol", "gamecube"),
            game("/g/unscanned.iso", "gamecube"),
        )
    private val matches =
        mapOf(
            "/g/zelda.iso" to MatchResult.Matched(rom(1, "The Wind Waker"), MatchedBy.HASH),
            "/g/xd.iso" to MatchResult.Several(listOf(rom(2, "XD"), rom(3, "XD hack"))),
            "/p/crisis.cso" to MatchResult.Matched(rom(4, null), MatchedBy.ID),
            "/g/homebrew.dol" to MatchResult.NotInRomm,
        )
    private val emulators = mapOf("gamecube" to "Dolphin", "psp" to "PPSSPP")

    private fun rows() = GameList.rows(games, matches, emulators)

    @Test
    fun eachRowNamesItsEmulator() {
        val all = rows()
        assertEquals(listOf("PPSSPP") + List(4) { "Dolphin" }, all.map { it.group })
        // RomM's game is a GameCube one in this test, and RomM knows better than the file's extension.
        val crisis = GameRow("/p/crisis.cso", "file4.iso", "PPSSPP", matches["/p/crisis.cso"], console = "GameCube")
        assertEquals(crisis, all.first())
    }

    @Test
    fun sortsByName() =
        assertEquals(
            listOf("homebrew", "The Wind Waker", "unscanned", "xd"),
            rows().filter { it.group == "Dolphin" }.map { it.title },
        )

    @Test
    fun emulatorNamesPreferWatchedOnes() {
        val definitions = DefinitionLoader.loadAll()
        assertEquals("ARMSX1", GameList.emulatorNames(definitions, emptySet())["psx"])
        assertEquals("DuckStation", GameList.emulatorNames(definitions, setOf("com.github.stenzek.duckstation"))["psx"])
        assertEquals("Dolphin", GameList.emulatorNames(definitions, emptySet())["wii"])
    }

    @Test
    fun switchTwoGroupsWithSwitch() {
        // Banana Native is the only one watched, and plays games that RomM has as switch-2. Its games read as switch.
        val names = GameList.emulatorNames(DefinitionLoader.loadAll(), setOf("dev.bananative.android"))
        val rows = GameList.rows(listOf(game("/s/game.nsp", "switch")), emptyMap(), names)
        assertEquals("Banana Native", rows.single().group)
    }

    /** Another emulator for the same system has no save of it, so a row there would wait for nothing. */
    @Test
    fun aGameThatOnlyAnEmulatorThatIsOffHasIsNotListed() {
        val inRomm = game("/g/blue.gb", "gb").copy(savedIn = setOf("org.off"), onlyInRomm = setOf("org.off"))
        val here = game("/g/red.gb", "gb").copy(savedIn = setOf("org.off"))
        val both = game("/g/gold.gb", "gb").copy(savedIn = setOf("org.off", "org.on"))
        val rows = GameList.rows(listOf(inRomm, here, both), emptyMap(), emulators, RowNotes(watched = setOf("org.on")))
        assertEquals(listOf("/g/gold.gb" to "org.on"), rows.map { it.path to it.pkg })
    }

    @Test
    fun platformWithoutAnEmulatorGroupsUnderItsName() {
        val rows =
            GameList.rows(
                listOf(game("/n/mario.z64", "n64")),
                emptyMap(),
                emulators,
            )
        assertEquals(GameRow("/n/mario.z64", "mario", "n64", null, console = "Nintendo 64"), rows.single())
    }

    @Test
    fun gameWithoutACoreIsMarked() {
        val rows =
            GameList.rows(
                games,
                matches,
                emulators,
                RowNotes(SyncRecords(noCore = setOf(GameKey("org.p", "/p/crisis.cso"))), setOf("org.p")),
            )
        assertEquals(listOf("/p/crisis.cso"), rows.filter { it.noCore }.map { it.path })
    }

    @Test
    fun gameRommLacksSaysWhereItsUploadStands() {
        val uploads =
            UploadRecords(
                games = mapOf("/g/homebrew.dol" to UploadRecord(1, 1, 3, "homebrew.dol", waitingForScan = true)),
                noPlatform = mapOf("/g/unscanned.iso" to "gamecube"),
            )
        val rows =
            GameList.rows(
                games,
                matches + ("/g/unscanned.iso" to MatchResult.NotInRomm),
                emulators,
                RowNotes(uploads = uploads),
            )
        assertEquals(
            mapOf(
                "/g/homebrew.dol" to UploadNote.WaitingForScan,
                "/g/unscanned.iso" to UploadNote.NoPlatform("gamecube"),
            ),
            rows.filter { it.upload != null }.associate { it.path to it.upload },
        )
    }

    @Test
    fun uploadedGameRommNowHasNeedsNoNote() {
        val uploads =
            UploadRecords(
                games =
                    mapOf(
                        "/g/zelda.iso" to UploadRecord(1, 1, 3, "zelda.iso", waitingForScan = true),
                    ),
            )
        val rows = GameList.rows(games, matches, emulators, RowNotes(uploads = uploads))
        assertEquals(emptyList(), rows.filter { it.upload != null })
    }

    @Test
    fun aReasonPlayingWontFixStandsInForTheMissingCore() {
        val path = "/p/crisis.cso"
        val key = GameKey("org.p", path)
        val records = SyncRecords(noCore = setOf(key), leftOut = mapOf(key to LeftOut.NO_CORE_INFO))
        val notes = RowNotes(records, setOf("org.p"))
        val row = GameList.rows(games, matches, emulators, notes).single { it.path == path }
        assertEquals(LeftOut.NO_CORE_INFO, row.leftOut)
        assertFalse(row.noCore)
    }

    @Test
    fun aFailedUploadIsNotedEvenOnceRommHasTheGame() {
        val path = "/p/crisis.cso"
        val uploads = UploadRecords(failed = mapOf(path to UploadFailure("RomM answered 413", "x.bin", 1, 1, false)))
        val rom = CatalogRom(1, "Crisis", "crisis.cso", "psp", null, emptyList(), null, emptySet())
        val inRomm = mapOf(path to MatchResult.Matched(rom, MatchedBy.ID))
        val rows = GameList.rows(games, inRomm, emulators, RowNotes(uploads = uploads))
        val row = rows.single { it.path == path }
        assertEquals(UploadNote.Failed("RomM answered 413", again = false), row.upload)
    }

    /** Peanuts Native's game showed under Asterwake only, as that plays Switch games too. */
    @Test
    fun eachEmulatorWithASaveHasARow() {
        val path = "/s/resonance.nsp"
        val switch = mapOf("switch" to "Asterwake")
        val records =
            SyncRecords(
                games = listOf("org.peanuts", "org.gone").associate { GameKey(it, path) to GameRecord(1, pkg = it) },
                leftOut =
                    mapOf(
                        GameKey("org.asterwake", path) to LeftOut.SHARED_FOLDER,
                        GameKey("org.eden", path) to LeftOut.NO_ID,
                    ),
            )
        val watched = setOf("org.peanuts", "org.asterwake", "org.eden", "org.banana")
        val notes = RowNotes(records, watched) { it.removePrefix("org.") }
        val game = game(path, "switch").copy(savedIn = setOf("org.banana"))
        val rows = GameList.rows(listOf(game), emptyMap(), switch, notes)
        assertEquals(listOf("asterwake", "peanuts"), rows.map { it.group })
        assertEquals(listOf(LeftOut.SHARED_FOLDER, null), rows.map { it.leftOut })
        assertEquals(listOf(listOf("org.asterwake"), listOf("org.peanuts")), rows.map { it.packages })
        // A game not in RomM has no record. The emulator whose save it is was noted with the file.
        val unsent = GameList.rows(listOf(game), emptyMap(), switch, RowNotes(watched = watched)).single()
        assertEquals("org.banana", unsent.pkg)
        assertEquals("Asterwake", GameList.rows(listOf(game), emptyMap(), switch).single().group)
    }

    private fun saved(
        pkg: String,
        folder: String,
        file: String,
        atMs: Long,
    ) = GameRecord(
        1,
        snapshot = mapOf(file to FileEntry(file, false, 1, 1)),
        pkg = pkg,
        uploadedAtMs = atMs,
        saveFolders = setOf("/data/$pkg", folder),
    )

    private fun groups(vararg records: GameRecord): List<GameRow> {
        val path = "/s/resonance.nsp"
        val id = GameIdentity("switch", SWITCH_ID, SWITCH_ID, SWITCH_ID, 0)
        val all = SyncRecords(records.associateBy { GameKey(it.pkg.orEmpty(), path) })
        val notes = RowNotes(all, records.mapNotNull { it.pkg }.toSet())
        return GameList.rows(listOf(game(path, "switch").copy(identity = id)), emptyMap(), emptyMap(), notes)
    }

    @Test
    fun emulatorsThatPlayOneSaveShareARow() {
        val file = "saves/$SWITCH_ID/file0"
        // One names the folder of all games, the other the folder of this game.
        val peanuts = saved("peanuts", "/sd/saves", file, 5)
        val asterwake = saved("asterwake", "/sd/saves/$SWITCH_ID", file, 9)
        val banana = saved("banana", "/sd/banana", file, 7)
        val rows = groups(peanuts, asterwake, banana)
        assertEquals(listOf("asterwake + peanuts", "banana"), rows.map { it.group })
        assertEquals(listOf(true, false), rows.map { it.sharesSave })
        // The versions are those of the one that synced last.
        assertEquals("asterwake", rows.first().pkg)
    }

    @Test
    fun emulatorsWithTheirOwnFilesInOneFolderDoNot() {
        val rows = groups(saved("melon", "/sd/nds", "Quest.sav", 5), saved("retroarch", "/sd/nds", "Quest.srm", 6))
        assertEquals(listOf("melon", "retroarch"), rows.map { it.group })
    }

    @Test
    fun aGameWithoutAnIdSharesItsRowByFolderAlone() {
        val path = "/p/crisis.cso"
        val left = GameKey("left", path)
        val records =
            listOf(saved("ppsspp", "/sd/psp", "SAVEDATA/a", 5), saved("gold", "/sd/psp", "SAVEDATA/a", 6))
                .map { if (it.pkg == "gold") it.copy(uploadedAtMs = null, pulledAtMs = 8) else it }
        val synced = records.associateBy { GameKey(it.pkg.orEmpty(), path) }
        val all = SyncRecords(synced, leftOut = mapOf(left to LeftOut.SHARED_FOLDER))
        val notes = RowNotes(all, setOf("ppsspp", "gold", "left"))
        val rows = GameList.rows(listOf(game(path, "psp")), emptyMap(), emulators, notes)
        assertEquals(listOf("gold + ppsspp" to "gold", "left" to "left"), rows.map { it.group to it.pkg })
        assertEquals(listOf(null, LeftOut.SHARED_FOLDER), rows.map { it.leftOut })
    }

    @Test
    fun aSaveThatOneOfItsEmulatorsSyncsIsNotLeftOut() {
        val path = "/p/crisis.cso"
        val records = listOf(saved("ppsspp", "/sd/psp", "SAVEDATA/a", 5), saved("gold", "/sd/psp", "SAVEDATA/a", 6))
        val synced = records.associateBy { GameKey(it.pkg.orEmpty(), path) }
        val left = { packages: List<String> ->
            val all = SyncRecords(synced, leftOut = packages.associate { GameKey(it, path) to LeftOut.NO_ID })
            GameList
                .rows(listOf(game(path, "psp")), emptyMap(), emulators, RowNotes(all, setOf("ppsspp", "gold")))
                .single()
                .leftOut
        }
        assertEquals(null, left(listOf("gold")))
        assertEquals(LeftOut.NO_ID, left(listOf("gold", "ppsspp")))
    }

    private companion object {
        const val SWITCH_ID = "0100606026F12000"
    }

    @Test
    fun theAppThatIsWatchedNamesAGameWithoutASave() {
        val names = GameList.emulatorNames(DefinitionLoader.loadAll(), setOf("com.armsx2"))
        assertEquals("ARMSX2", names["ps2"])
        val both = GameList.emulatorNames(DefinitionLoader.loadAll(), setOf("xyz.aethersx2.android", "com.armsx2"))
        assertEquals("ARMSX2 and NetherSX2", both["ps2"])
        val switch = setOf("dev.eden.eden_emulator", "dev.igawa6.edenduo", "dev.nxnative.android.peanuts")
        val all = GameList.emulatorNames(DefinitionLoader.loadAll(), switch)
        assertEquals("Eden, Eden Duo and Peanuts Native", all["switch"])
    }

    private fun away(
        vararg packages: String,
        path: String = "/g/zelda.iso",
    ) = game(path, "gamecube").copy(savedIn = packages.toSet(), onlyInRomm = packages.toSet())

    private fun rowsOf(
        games: List<LocalGame>,
        records: SyncRecords = SyncRecords(),
        match: Map<String, MatchResult> = matches,
    ) = GameList.rows(games, match, emulators, RowNotes(records, setOf("a", "b", "c")))

    @Test
    fun aSaveOnlyRommHasIsOneRowUnderTheEmulatorPlayedMost() {
        val played = SyncRecords(games = mapOf(GameKey("b", "/g/other.iso") to GameRecord(5)))
        val row = rowsOf(listOf(away("a", "b")), played).single()
        assertEquals("b" to true, row.pkg to row.onlyInRomm)
        // One that was never set up can't take the save.
        val unset = played.copy(notSetUp = setOf("b"))
        assertEquals("a", rowsOf(listOf(away("a", "b")), unset).single().pkg)
    }

    @Test
    fun anEmulatorWithASaveHereHidesThoseWithout() {
        val row = rowsOf(listOf(away("a", "b").copy(savedIn = setOf("a", "b", "c")))).single()
        assertEquals("c" to false, row.pkg to row.onlyInRomm)
    }

    @Test
    fun aGameWithNoSaveAnywhereOrOneUnderAnotherFileHasNoRow() {
        assertEquals(emptyList(), rowsOf(listOf(away("a", path = "/g/homebrew.dol"))))
        val twin = away("a", path = "/g/copy.iso")
        val here = game("/g/zelda.iso", "gamecube").copy(savedIn = setOf("a"))
        val match = matches + (twin.path to matches.getValue(here.path))
        assertEquals(listOf(here.path), rowsOf(listOf(twin, here), match = match).map { it.path })
    }

    @Test
    fun aGameThatWaitsNamesWhatStoppedItsEmulator() {
        val here = listOf(game("/g/zelda.iso", "gamecube").copy(savedIn = setOf("a")))
        val stopped = SyncRecords(emulatorErrors = mapOf("a" to EmulatorError("The folder is gone", 1)))
        assertEquals("The folder is gone", rowsOf(here, stopped).single().stopped)
        val ran = SyncRecords(emulatorErrors = mapOf("a" to EmulatorError("A note", 1, ran = true)))
        assertEquals(null, rowsOf(here, ran).single().stopped)
    }

    @Test
    fun aSaveOnlyRommHasSaysHowManyCoresCouldPlayIt() {
        val cores = listOf(CoreChoice("mgba", "mGBA"), CoreChoice("gpsp", "gpSP"))
        val asked = SyncRecords(coreQuestions = mapOf(GameKey("a", "/g/zelda.iso") to cores))
        assertEquals(2, rowsOf(listOf(away("a")), asked).single().cores)
        assertEquals(0, rowsOf(listOf(away("a"))).single().cores)
    }

    /** Every game of a system can have a save on its shared card, until a sync looks. */
    @Test
    fun aGameWithoutASaveOnTheSharedCardIsNotListed() {
        val game = game("/g/zelda.iso", "gamecube").copy(savedIn = setOf("a", "b"))
        val none = SyncRecords(withoutSave = mapOf(GameKey("a", game.path) to "l", GameKey("b", game.path) to "l"))
        assertEquals(emptyList(), rowsOf(listOf(game), none))
        val inOne = none.copy(withoutSave = mapOf(GameKey("a", game.path) to "l"))
        assertEquals(listOf("b"), rowsOf(listOf(game), inOne).map { it.pkg })
        // Nothing looks for its save now, so a new one would stay hidden.
        assertEquals(1, rowsOf(listOf(game), none, mapOf(game.path to MatchResult.NotInRomm)).size)
        assertEquals(
            listOf("a"),
            rowsOf(listOf(game), none.copy(noCore = setOf(GameKey("a", game.path)))).map { it.pkg },
        )
        // One that synced before stays, as RomM has its save.
        val synced = none.copy(games = mapOf(GameKey("a", game.path) to GameRecord(5)))
        assertEquals(listOf("a"), rowsOf(listOf(game), synced).map { it.pkg })
    }

    @Test
    fun emulatorsKeptAtTheSameSaveShareARow() {
        val path = "/s/resonance.nsp"
        val packages = listOf("org.a", "org.b", "org.c")
        val records = SyncRecords(packages.associate { GameKey(it, path) to GameRecord(1, pkg = it) })
        val members = listOf("org.a", "org.b").associateWith { Member("1", emptyMap(), 1) }
        val shares = ShareRecords(mapOf(path to SharedSave("1", 1, members)))
        val notes =
            RowNotes(records, packages.toSet(), shares = shares, usable = { _, pkg -> pkg == "org.a" }) {
                it.removePrefix("org.")
            }
        val rows = GameList.rows(listOf(game(path, "switch")), emptyMap(), emptyMap(), notes)
        assertEquals(listOf("a + b", "c"), rows.map { it.group })
        assertEquals(listOf(true, false), rows.map { it.sharesSave })
        assertEquals(listOf(true, false), rows.map { it.usable })
    }

    @Test
    fun aCopyThatFailedIsToldByTheNameOfTheEmulator() {
        val path = "/s/resonance.nsp"
        val records = SyncRecords(mapOf(GameKey("org.a", path) to GameRecord(1, pkg = "org.a")))
        val shares = ShareRecords(failures = mapOf(path to mapOf("org.b" to "full", "org.off" to "gone")))
        val notes = RowNotes(records, setOf("org.a", "org.b"), shares = shares) { it.removePrefix("org.") }
        val row = GameList.rows(listOf(game(path, "switch")), emptyMap(), emptyMap(), notes).single()
        assertEquals(mapOf("b" to "full"), row.notCopied)
        assertEquals(row.notCopied, StatusRows.all(emptyList(), emptyList(), listOf(row)).single().notCopied)
    }

    /** Nothing failed, so it isn't told as a copy that did. */
    @Test
    fun emulatorsThatNoLongerShareASaveAreNamed() {
        val path = "/s/halo.iso"
        val packages = setOf("org.b", "org.a")
        val records = SyncRecords(packages.associate { GameKey(it, path) to GameRecord(1, pkg = it) })
        val shares = ShareRecords(parted = mapOf(path to Parted(packages + "org.off", 1)))
        val rows = { watched: Set<String>, file: String ->
            val notes = RowNotes(records, watched, shares = shares) { it.removePrefix("org.") }
            GameList.rows(listOf(game(file, "xbox")), emptyMap(), emptyMap(), notes)
        }
        val row = rows(packages, path).first()
        assertEquals(listOf("a", "b"), row.parted)
        assertEquals(emptyMap(), row.notCopied)
        assertEquals(row.parted, StatusRows.all(emptyList(), emptyList(), listOf(row)).first().parted)
        // With one of them off, there is no pair to tell of.
        assertEquals(emptyList(), rows(setOf("org.a"), path).first().parted)
        assertEquals(emptyList(), rows(packages, "/s/other.iso").first().parted)
    }
}
