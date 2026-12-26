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
}
