package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.library.FileHashes
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MatcherTest {
    private val hashes = FileHashes("0badf00d", "a".repeat(32), "b".repeat(40))
    private var hashed = 0
    private var hashesOnDemand: FileHashes = hashes
    private val matcher =
        Matcher { game ->
            hashed++
            game.copy(hashes = hashesOnDemand)
        }

    private fun rom(
        id: Int,
        platform: String = "ngc",
        titleId: String? = null,
        vararg hashes: String,
    ) = CatalogRom(id, "Game $id", "game$id.iso", platform, titleId, emptyList(), null, hashes.toSet())

    private fun titled(
        id: Int,
        fsName: String,
        platform: String = "ngc",
        regions: List<String> = emptyList(),
    ) = CatalogRom(id, null, fsName, platform, null, regions, null, emptySet())

    private fun unknown(
        path: String,
        platform: String = "gamecube",
    ) = game(path = path, platform = platform, titleId = "", hashes = FileHashes("1", "2", "3"))

    private fun game(
        path: String = "/games/x.iso",
        platform: String = "gamecube",
        titleId: String = "47534845",
        hashes: FileHashes? = this.hashes,
    ) = LocalGame(path, 10, 1, platform, GameIdentity(platform, titleId, "GSHE", "GSHE", 0), hashes)

    private fun match(
        game: LocalGame,
        vararg roms: CatalogRom,
        answers: MatchAnswers = MatchAnswers(emptyMap()),
    ) = matcher.match(game, RommCatalog(roms.toList()), answers)

    @Test
    fun answerWins() {
        val byHash = rom(1, hashes = arrayOf(hashes.md5))
        val chosen = rom(2)
        assertEquals(
            MatchResult.Matched(chosen, MatchedBy.ANSWER),
            match(game(), byHash, chosen, answers = MatchAnswers(mapOf("/games/x.iso" to 2))),
        )
    }

    @Test
    fun answerNotInRomm() {
        val byHash = rom(1, hashes = arrayOf(hashes.md5))
        assertEquals(
            MatchResult.NotInRomm,
            match(game(), byHash, answers = MatchAnswers(mapOf("/games/x.iso" to null))),
        )
    }

    @Test
    fun answerForAGameRommNoLongerHasIsIgnored() {
        val byHash = rom(1, hashes = arrayOf(hashes.sha1))
        assertEquals(
            MatchResult.Matched(byHash, MatchedBy.HASH),
            match(game(), byHash, answers = MatchAnswers(mapOf("/games/x.iso" to 99))),
        )
    }

    @Test
    fun hashMatches() {
        val wanted = rom(1, hashes = arrayOf("ffffffff", hashes.sha1))
        assertEquals(MatchResult.Matched(wanted, MatchedBy.HASH), match(game(titleId = "00000000"), rom(2), wanted))
    }

    @Test
    fun crcAloneDoesNotMatch() {
        assertEquals(MatchResult.NotInRomm, match(game(titleId = "00000000"), rom(1, hashes = arrayOf(hashes.crc32))))
    }

    @Test
    fun sameHashTwiceIsSeveral() {
        val a = rom(1, hashes = arrayOf(hashes.md5))
        val b = rom(2, platform = "gamecube", hashes = arrayOf(hashes.md5))
        assertEquals(MatchResult.Several(listOf(a, b)), match(game(), a, b))
    }

    @Test
    fun hashMatchOnAnotherPlatformIsIgnored() {
        // A save uploaded to another platform's game would land where this emulator never looks.
        val wii = rom(2, platform = "wii", hashes = arrayOf(hashes.md5))
        assertEquals(MatchResult.NotInRomm, match(game(titleId = "00000000"), wii))
        val gamecube = rom(1, hashes = arrayOf(hashes.md5))
        assertEquals(MatchResult.Matched(gamecube, MatchedBy.HASH), match(game(), gamecube, wii))
    }

    @Test
    fun gameOfUnknownPlatformMatchesAHashAnywhere() {
        val wii = rom(2, platform = "wii", hashes = arrayOf(hashes.md5))
        val unknown = LocalGame("/games/x.iso", 10, 1, null, null, hashes)
        assertEquals(MatchResult.Matched(wii, MatchedBy.HASH), match(unknown, wii))
    }

    @Test
    fun idMatchesOnSamePlatform() {
        val wanted = rom(1, titleId = "47534845")
        assertEquals(MatchResult.Matched(wanted, MatchedBy.ID), match(game(), wanted))
    }

    @Test
    fun idIsComparedWithoutCase() {
        val wanted = rom(1, platform = "switch", titleId = "0100F2C0115B6000")
        assertEquals(
            MatchResult.Matched(wanted, MatchedBy.ID),
            match(game(platform = "switch", titleId = "0100f2c0115b6000"), wanted),
        )
    }

    @Test
    fun idOnOtherPlatformDoesNotMatch() {
        assertEquals(MatchResult.NotInRomm, match(game(), rom(1, platform = "wii", titleId = "47534845")))
    }

    @Test
    fun otherRegionDoesNotMatch() {
        // GSHP on the device, GSHE in RomM.
        assertEquals(MatchResult.NotInRomm, match(game(titleId = "47534850"), rom(1, titleId = "47534845")))
    }

    @Test
    fun twoRomsWithIdIsSeveral() {
        val a = rom(1, titleId = "47534845")
        val b = rom(2, titleId = "47534845")
        assertEquals(MatchResult.Several(listOf(a, b)), match(game(), a, b))
    }

    @Test
    fun largeFileHashedOnlyWhenIdFails() {
        val wanted = rom(1, hashes = arrayOf(hashes.md5))
        assertEquals(
            MatchResult.Matched(wanted, MatchedBy.HASH),
            match(game(hashes = null, titleId = "00000000"), wanted),
        )
        assertEquals(1, hashed)
    }

    @Test
    fun largeFileIsNotHashedWhenIdMatches() {
        val wanted = rom(1, titleId = "47534845")
        assertEquals(MatchResult.Matched(wanted, MatchedBy.ID), match(game(hashes = null), wanted))
        assertEquals(0, hashed)
    }

    @Test
    fun largeFileWithSeveralByIdIsHashedToPickOne() {
        val a = rom(1, titleId = "47534845")
        val b = rom(2, titleId = "47534845", hashes = arrayOf(hashes.sha1))
        assertEquals(MatchResult.Matched(b, MatchedBy.HASH), match(game(hashes = null), a, b))
        assertEquals(1, hashed)
    }

    @Test
    fun largeFileWithSeveralByIdAndNoHashMatchStaysSeveral() {
        val a = rom(1, titleId = "47534845")
        val b = rom(2, titleId = "47534845")
        assertEquals(MatchResult.Several(listOf(a, b)), match(game(hashes = null), a, b))
    }

    @Test
    fun nothingIsNotInRomm() {
        assertEquals(
            MatchResult.NotInRomm,
            match(game(hashes = null), rom(1, titleId = "1"), rom(2, hashes = arrayOf("c".repeat(32)))),
        )
        assertEquals(1, hashed)
    }

    @Test
    fun gameWithoutIdMatchesByHashOnly() {
        val gba = LocalGame("/g/a.gba", 10, 1, "gba", GameIdentity("gba", "", "", "", 0), hashes)
        val wanted = rom(1, platform = "gba", titleId = null, hashes = arrayOf(hashes.md5))
        assertEquals(
            MatchResult.Matched(wanted, MatchedBy.HASH),
            matcher.match(gba, RommCatalog(listOf(wanted)), MatchAnswers(emptyMap())),
        )
        val unknown = LocalGame("/g/b.iso", 10, 1, null, null, null)
        assertEquals(
            MatchResult.NotInRomm,
            matcher.match(unknown, RommCatalog(listOf(rom(2, titleId = ""))), MatchAnswers(emptyMap())),
        )
    }

    @Test
    fun platformAliasesMatch() {
        assertEquals(true, PlatformSlugs.same("ngc", "gamecube"))
        assertEquals(true, PlatformSlugs.same("GC", "ngc"))
        assertEquals(true, PlatformSlugs.same("n3ds", "3ds"))
        assertEquals(true, PlatformSlugs.same("ps", "psx"))
        assertEquals(true, PlatformSlugs.same("ps2", "ps2"))
        assertEquals(false, PlatformSlugs.same("ps", "ps2"))
        assertEquals(false, PlatformSlugs.same("wii", "gamecube"))
        val wanted = rom(1, platform = "gc", titleId = "47534845")
        assertEquals(MatchResult.Matched(wanted, MatchedBy.ID), match(game(), wanted))
    }

    @Test
    fun matchesByTitleWhenHashAndIdDont() {
        val rom = titled(5, "Luigi's Mansion (USA).rvz")
        assertEquals(MatchResult.Matched(rom, MatchedBy.TITLE), match(unknown("/games/Luigi's Mansion (USA).iso"), rom))
    }

    @Test
    fun titleMatchesRommsDisplayName() {
        val rom = CatalogRom(5, "Luigi's Mansion", "GLME01.iso", "ngc", null, emptyList(), null, emptySet())
        assertEquals(MatchResult.Matched(rom, MatchedBy.TITLE), match(unknown("/games/Luigis Mansion.iso"), rom))
    }

    @Test
    fun titleMatchKeepsRegionsApart() {
        val rom = titled(5, "Mario Kart Double Dash.iso", regions = listOf("Europe"))
        assertEquals(MatchResult.NotInRomm, match(unknown("/games/Mario Kart Double Dash (USA).iso"), rom))
    }

    @Test
    fun regionTagInRommsFileNameCountsToo() {
        val rom = titled(5, "Mario Kart Double Dash (Japan).iso")
        assertEquals(MatchResult.NotInRomm, match(unknown("/games/Mario Kart Double Dash (USA).iso"), rom))
    }

    @Test
    fun worldMatchesAnyRegion() {
        val rom = titled(5, "Tetris (World).iso")
        assertEquals(MatchResult.Matched(rom, MatchedBy.TITLE), match(unknown("/games/Tetris (USA).iso"), rom))
    }

    @Test
    fun sameTitleTwiceAsks() {
        val first = titled(5, "Pikmin.iso")
        val second = titled(6, "Pikmin (Rev 1).iso")
        assertEquals(MatchResult.Several(listOf(first, second)), match(unknown("/games/Pikmin.iso"), first, second))
    }

    @Test
    fun titleOnlyOnTheSamePlatform() {
        val rom = titled(5, "Pikmin.iso", platform = "wii")
        assertEquals(MatchResult.NotInRomm, match(unknown("/games/Pikmin.iso"), rom))
    }

    @Test
    fun idStillWinsOverTitle() {
        val byId = rom(1, titleId = "47534845")
        val byTitle = titled(5, "x.iso")
        assertEquals(
            MatchResult.Matched(byId, MatchedBy.ID),
            match(game(hashes = FileHashes("1", "2", "3")), byId, byTitle),
        )
    }

    @Test
    fun gameWithoutAPlatformIsNotMatchedByTitle() {
        val rom = titled(5, "Pikmin.iso")
        val game = LocalGame("/games/Pikmin.iso", 10, 1, null, null, FileHashes("1", "2", "3"))
        assertEquals(MatchResult.NotInRomm, match(game, rom))
    }

    @Test
    fun titleMatchSkipsARommGameWithAnotherTitleId() {
        val europe = CatalogRom(5, null, "Zelda Wind Waker.iso", "ngc", "GZLP01", emptyList(), null, emptySet())
        val disc = game(path = "/games/Zelda Wind Waker.iso", titleId = "GZLE01", hashes = FileHashes("1", "2", "3"))
        assertEquals(MatchResult.NotInRomm, match(disc, europe))
    }

    @Test
    fun titleMatchTakesARommGameWithoutATitleId() {
        val rom = CatalogRom(5, null, "Zelda Wind Waker.iso", "ngc", null, emptyList(), null, emptySet())
        val disc = game(path = "/games/Zelda Wind Waker.iso", titleId = "GZLE01", hashes = FileHashes("1", "2", "3"))
        assertEquals(MatchResult.Matched(rom, MatchedBy.TITLE), match(disc, rom))
    }

    @Test
    fun aLargeFileIsHashedOnlyWhenAGameOfItsSystemCouldBeIt() {
        val file = game(titleId = "", hashes = null)
        val other = rom(1).copy(sizes = setOf(11))

        fun hashedFor(rom: CatalogRom): Boolean {
            var hashed = false
            Matcher { it.also { hashed = true } }.match(file, RommCatalog(listOf(rom)), MatchAnswers())
            return hashed
        }
        assertFalse(hashedFor(other))
        assertTrue(hashedFor(other.copy(sizes = setOf(10))))
        assertFalse(hashedFor(other.copy(sizes = setOf(10), platformSlug = "ps2")))
        // An archive's size isn't its game's, and an old copy of RomM's games has none.
        assertTrue(hashedFor(other.copy(fsName = "game.7z")))
        assertTrue(hashedFor(other.copy(sizes = emptySet())))
        val zipped = file.copy(contentSize = 11)
        var hashed = false
        Matcher { it.also { hashed = true } }.match(zipped, RommCatalog(listOf(other)), MatchAnswers())
        assertTrue(hashed)
    }

    private fun switch(
        name: String,
        titleId: String = "",
        hashes: FileHashes? = null,
    ) = LocalGame(
        "/games/$name",
        10,
        1,
        "switch",
        titleId.takeIf { it.isNotEmpty() }?.let { GameIdentity("switch", it, it, it, 0) },
        hashes,
    )

    private fun switchRom(
        id: Int,
        fsName: String,
        titleId: String? = null,
    ) = titled(id, fsName, "switch").copy(titleId = titleId, sizes = setOf(11), hashes = setOf(hashes.md5))

    private val zelda = "0100F2C0115B6000"

    @Test
    fun aGameOfASystemWithIdsIsFoundWithoutItsHash() {
        val named = switchRom(1, "Zelda [$zelda][v0].nsp")
        assertEquals(MatchResult.Matched(named, MatchedBy.ID), match(switch("z.nsp", zelda), named))
        assertEquals(MatchResult.Matched(named, MatchedBy.ID), match(switch("z [$zelda].xci"), named))
        val untagged = switchRom(2, "Zelda.nsp")
        assertEquals(MatchResult.Matched(untagged, MatchedBy.TITLE), match(switch("Zelda [US].xci", zelda), untagged))
        // RomM keeps this one in an archive, which could hold a file of any size.
        assertEquals(MatchResult.NotInRomm, match(switch("Other.nsp", zelda), switchRom(3, "Quest.zip")))
        val twice = listOf(switchRom(4, "a [$zelda].nsp"), switchRom(5, "b.nsp", zelda))
        assertEquals(MatchResult.Several(twice), match(switch("z.nsp", zelda), *twice.toTypedArray()))
        assertEquals(0, hashed)
    }

    @Test
    fun anUpdateInRommIsNotTheGame() {
        // RomM gives the update its game's ID.
        val base = switchRom(1, "Zelda [$zelda][v0].nsp", zelda)
        val update = switchRom(2, "Zelda [0100F2C0115B6800][v131072].nsp", zelda)
        assertEquals(MatchResult.Matched(base, MatchedBy.ID), match(switch("z.nsp", zelda), base, update))
        // Nor by its name.
        assertEquals(MatchResult.NotInRomm, match(switch("Zelda.nsp", zelda), update.copy(sizes = setOf(1))))
    }

    @Test
    fun severalRommGamesWithOneIdAreToldApartByNameThenHash() {
        val dump = switchRom(1, "Zelda.nsp", zelda)
        val other = switchRom(2, "Zelda.xci", zelda).copy(sizes = setOf(10), hashes = setOf("other"))
        assertEquals(MatchResult.Matched(dump, MatchedBy.ID), match(switch("Zelda.nsp", zelda), dump, other))
        assertEquals(0, hashed)
        assertEquals(MatchResult.Matched(dump, MatchedBy.HASH), match(switch("z.nsp", zelda), dump, other))
        assertEquals(1, hashed)
    }

    @Test
    fun aGameOfASystemWithIdsIsHashedForARommGameOfItsSizeWithoutAnId() {
        val sameSize = switchRom(1, "Quest.nsp").copy(sizes = setOf(10))
        assertEquals(MatchResult.Matched(sameSize, MatchedBy.HASH), match(switch("z.nsp", zelda), sameSize))
        assertEquals(1, hashed)
        hashesOnDemand = FileHashes("1", "2", "3")
        assertEquals(MatchResult.NotInRomm, match(switch("z.nsp", zelda), sameSize))
        val other = sameSize.copy(titleId = "0100000000010000")
        assertEquals(MatchResult.NotInRomm, match(switch("z.nsp", zelda), other))
        assertEquals(2, hashed)
        val unreadable = Matcher { it }.match(switch("z.nsp", zelda), RommCatalog(listOf(sameSize)), MatchAnswers())
        assertEquals(MatchResult.NotInRomm, unreadable)
    }

    @Test
    fun aGameToSendIsHashedWhenRommMayHaveIt() {
        val archive = switchRom(1, "Quest.zip")
        val thorough = Matcher(thorough = true) { it.copy(hashes = hashes) }
        val found = thorough.match(switch("z.nsp", zelda), RommCatalog(listOf(archive)), MatchAnswers())
        assertEquals(MatchResult.Matched(archive, MatchedBy.HASH), found)
    }

    @Test
    fun whatSigilTakesForAnIdInADiscsHeaderIsNoId() {
        val ciso = rom(1, titleId = "4349534F")
        assertEquals(null, TitleIds.of(ciso))
        val disc = game(path = "/games/Game 1.ciso", hashes = FileHashes("1", "2", "3"))
        assertEquals(MatchResult.Matched(ciso, MatchedBy.TITLE), match(disc, ciso))
    }

    @Test
    fun idsInFileNames() {
        assertEquals(zelda, TitleIds.inName("switch-2", "Zelda [US][$zelda][v0].nsp"))
        assertEquals(null, TitleIds.inName("switch", "Zelda [0100F2C0115B6800][v65536].nsp"))
        assertEquals(null, TitleIds.inName("switch", "Zelda.nsp"))
        assertEquals("0004000000055D00", TitleIds.inName("n3ds", "Pokemon [0004000000055D00].cci"))
        assertEquals("10143500", TitleIds.inName("wiiu", "Mario [0005000010143500].wua"))
        assertEquals("BLUS31426", TitleIds.inName("ps3", "Demon [BLUS-31426].iso"))
        assertEquals("PCSE00001", TitleIds.inName("psvita", "PCSE00001.vpk"))
        assertEquals(null, TitleIds.inName("ps3", "Game 12345.iso"))
        assertEquals(null, TitleIds.inName("ps2", "SLUS-20312.iso"))
        assertFalse(TitleIds.areOn(null))
    }

    private fun disc(
        id: Int,
        fsName: String,
        titleId: String?,
        size: Long = 10,
    ) = CatalogRom(id, "Game", fsName, "ngc", titleId, emptyList(), null, setOf(hashes.md5), setOf(size))

    @Test
    fun aFileOfTheSameNameAndSizeIsNotHashed() {
        val same = disc(1, "Game (USA).iso", "47534845")
        val other = disc(2, "Game (US).iso", "47534845")
        val here = game("/games/Game (USA).iso", hashes = null)
        assertEquals(MatchResult.Matched(same, MatchedBy.ID), match(here, same, other))
        val unnamed = disc(1, "Game (USA).iso", null)
        assertEquals(MatchResult.Matched(unnamed, MatchedBy.TITLE), match(here, unnamed, other))
        assertEquals(0, hashed)
    }

    @Test
    fun aFileOfTheSameNameButAnotherSizeOrIdIsHashed() {
        val other = disc(2, "Game (US).iso", "47534845").copy(hashes = emptySet())
        val here = game("/games/Game (USA).iso", hashes = null)
        val resized = disc(1, "Game (USA).iso", "47534845", size = 11)
        assertEquals(MatchResult.Matched(resized, MatchedBy.HASH), match(here, resized, other))
        val renumbered = disc(1, "Game (USA).iso", "47534850")
        assertEquals(MatchResult.Matched(other, MatchedBy.ID), match(here, renumbered, other))
        assertEquals(1, hashed)
        // With no ID here, the name and size are enough.
        val nameless = game("/games/Game (USA).iso", titleId = "", hashes = null)
        assertEquals(MatchResult.Matched(renumbered, MatchedBy.TITLE), match(nameless, renumbered, other))
        val unknown = LocalGame("/games/Game (USA).iso", 10, 1, null, null, null)
        assertEquals(MatchResult.Matched(renumbered, MatchedBy.HASH), match(unknown, renumbered, other))
    }

    @Test
    fun aGameToSendToRommIsHashedWhateverItsName() {
        val same = disc(1, "Game (USA).iso", "47534845")
        val thorough = Matcher(thorough = true) { it.copy(hashes = hashes).also { hashed++ } }
        val twin = disc(2, "Game (US).iso", "47534845").copy(hashes = emptySet())
        val catalog = RommCatalog(listOf(same, twin))
        val here = game("/games/Game (USA).iso", hashes = null)
        assertEquals(MatchResult.Matched(same, MatchedBy.HASH), thorough.match(here, catalog, MatchAnswers(emptyMap())))
        assertEquals(1, hashed)
    }

    /** An update can stand in for a game whose own file gives no ID. Its save is the game's all the same. */
    @Test
    fun anUpdateUnderItsOwnNameIsStillTheGames() {
        val name = "Zelda [0100F2C0115B6800][v131072].nsp"
        val base = switchRom(1, "Zelda [$zelda][v0].nsp", zelda)
        val update = switchRom(2, name, zelda).copy(sizes = setOf(10))
        assertEquals(MatchResult.Matched(base, MatchedBy.ID), match(switch(name, zelda), base, update))
    }

    /** A sheet names tracks, and many games have the very same one. */
    private fun sheet(
        path: String = "/games/Sonic/disc.gdi",
        titleId: String = "MK-51000",
    ) = LocalGame(path, 90, 1, "dreamcast", GameIdentity("dreamcast", titleId, titleId, titleId, 0), hashes)

    private fun dreamcastRom(
        id: Int,
        name: String,
        titleId: String? = null,
    ) = CatalogRom(id, name, name, "dc", titleId, emptyList(), null, setOf(hashes.md5, hashes.sha1), setOf(90, 1000))

    @Test
    fun theHashOfASheetOnlyLeadsToAQuestion() {
        val taxi = dreamcastRom(1, "Crazy Taxi")
        listOf("disc.gdi", "disc.CUE", "disc.m3u").forEach { name ->
            val file = sheet("/games/Sonic/$name")
            assertEquals(MatchResult.NotInRomm, match(file, dreamcastRom(1, "Crazy Taxi", "MK-51035")), name)
            assertEquals(MatchResult.Several(listOf(taxi)), match(file, taxi), name)
            val unnamed = sheet("/games/Sonic/$name", titleId = "")
            val known = dreamcastRom(2, "Skies", "MK-52001")
            assertEquals(MatchResult.Several(listOf(taxi, known)), match(unnamed, taxi, known), name)
            assertEquals(MatchResult.NotInRomm, match(file, taxi.copy(hashes = setOf("other"))), name)
            // With its hash yet to be read too, as before a game is sent to RomM.
            val thorough = Matcher(thorough = true) { it.copy(hashes = hashes) }
            val late = thorough.match(file.copy(hashes = null), RommCatalog(listOf(taxi)), MatchAnswers())
            assertEquals(MatchResult.Several(listOf(taxi)), late, name)
        }
    }

    @Test
    fun aSheetIsFoundByItsIdOrName() {
        val sonic = dreamcastRom(2, "Sonic Adventure", "MK-51000")
        val taxi = dreamcastRom(1, "Crazy Taxi", "MK-51035")
        assertEquals(MatchResult.Matched(sonic, MatchedBy.ID), match(sheet(), taxi, sonic))
        val named = sheet("/games/Sonic Adventure.cue", titleId = "")
        assertEquals(MatchResult.Matched(sonic, MatchedBy.TITLE), match(named, taxi, sonic))
    }

    /** RomM has one ID for the whole set, that of its first disc. */
    @Test
    fun aLaterDiscOfASetIsFoundThoughItsIdDiffers() {
        val set = dreamcastRom(3, "Skies", "MK-52001").copy(fsName = "Skies")
        val second = sheet("/games/Skies (Disc 2).cue", "MK-52002")
        assertEquals(MatchResult.Matched(set, MatchedBy.TITLE), match(second, set))
        assertEquals(MatchResult.NotInRomm, match(second, set.copy(hashes = setOf("other"))))
        assertEquals(MatchResult.NotInRomm, match(second, set.copy(sizes = setOf(90))))
        assertEquals(MatchResult.NotInRomm, match(sheet("/games/Skies.cue", "MK-52002"), set))
        val unreadable = Matcher { it }.match(second.copy(hashes = null), RommCatalog(listOf(set)), MatchAnswers())
        assertEquals(MatchResult.NotInRomm, unreadable)
        // The disc's own image is hashed whole, so its hash tells.
        val image = second.copy(path = "/games/Skies (Disc 2).chd")
        assertEquals(MatchResult.Matched(set, MatchedBy.HASH), match(image, set))
    }

    /** The very same bytes are the same game, whatever ID RomM read from them. */
    @Test
    fun aFileWithRommsHashIsTheGameWhateverItsId() {
        val other = rom(1, titleId = "00000001", hashes = arrayOf(hashes.md5))
        assertEquals(MatchResult.Matched(other, MatchedBy.HASH), match(game(), other))
    }

    @Test
    fun aGameOfAnotherRegionByItsShortTagIsNoMatch() {
        val usa = titled(1, "Quest (U) [!].gba", "gba", listOf("USA"))
        assertEquals(MatchResult.NotInRomm, match(unknown("/g/Quest (J).gba", "gba"), usa))
        assertEquals(MatchResult.Matched(usa, MatchedBy.TITLE), match(unknown("/g/Quest (USA).gba", "gba"), usa))
    }

    @Test
    fun aGameWithAFileGoesBeforeOneWithout() {
        val gone = rom(1, titleId = "47534845", hashes = arrayOf(hashes.md5)).copy(hasFile = false)
        val there = gone.copy(id = 2, hasFile = true)
        assertEquals(MatchResult.Matched(there, MatchedBy.HASH), match(game(), gone, there))
        assertEquals(
            MatchResult.Matched(there, MatchedBy.ID),
            match(game(hashes = FileHashes("1", "2", "3")), gone, there),
        )
        assertEquals(MatchResult.Matched(gone, MatchedBy.HASH), match(game(), gone))
        val named = titled(3, "Quest.gba", "gba")
        val owned = named.copy(id = 4, hasFile = false)
        assertEquals(MatchResult.Matched(named, MatchedBy.TITLE), match(unknown("/g/Quest.gba", "gba"), named, owned))
    }
}
