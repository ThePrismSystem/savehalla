package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.library.FileHashes
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** What beta.1 left on a device whose discs it matched by the hash of their sheets. */
class MatchedGamesTest : EmulatorSyncFixture() {
    private val flycast = "com.flycast.emulator"
    private val definition =
        dolphin.copy(
            id = "flycast",
            packages = listOf(flycast),
            platforms = listOf("dreamcast"),
            extensions = mapOf("dreamcast" to listOf("gdi", "chd")),
        )
    private val hashes = FileHashes("c", "m", "s")
    private val taxi = romOf(5, "Crazy Taxi", "MK-51035")
    private val path = "/games/Sonic Adventure/disc.gdi"
    private val key = GameKey(flycast, path)

    private fun romOf(
        id: Int,
        name: String,
        titleId: String?,
    ) = CatalogRom(id, name, name, "dc", titleId, emptyList(), null, setOf("m", "s"), setOf(90, 1000))

    private fun sheet(
        path: String,
        titleId: String? = "MK-51000",
    ) = LocalGame(
        path,
        90,
        1,
        "dreamcast",
        titleId?.let { GameIdentity("dreamcast", it, it, it, 0) },
        hashes,
        savedIn = setOf(flycast),
    )

    private fun synced(
        path: String,
        file: LocalGame = sheet(path),
    ) {
        library.write(LibraryIndex(listOf(file)))
        val game = GameKey(flycast, path)
        val conflict = Conflict(path, 5, flycast, remoteId = 50)
        records.update {
            it.copy(
                games = it.games + (game to GameRecord(5, contentHash = "h", uploadedAtMs = 1, pkg = flycast)),
                conflicts = it.conflicts + (conflict.key to conflict),
                answers = it.answers + (conflict.key to Answer(Choice.KEEP_ROMM, remoteId = 50)),
            )
        }
    }

    private fun targets(
        vararg roms: CatalogRom,
        hash: Boolean = true,
    ) = MatchedGames(stores, scanner().reader)
        .targets(definition, flycast, RommCatalog(roms.toList()), hash)
        .first
        .map { it.romId }

    private fun scanner() = LibraryScanner(listOf(definition), identifier)

    @Test
    fun aDiscSyncedAsAnotherGameIsLetGo() {
        synced(path)
        assertEquals(emptyList(), targets(taxi))
        assertEquals(emptyMap(), records.read().games)
        assertEquals(emptyMap(), records.read().conflicts)
        assertEquals(emptyMap(), records.read().answers)
    }

    @Test
    fun itGoesToItsOwnGameOnceRommHasIt() {
        synced(path)
        assertEquals(listOf(6), targets(taxi, romOf(6, "Sonic Adventure", "MK-51000")))
        assertEquals(emptyMap(), records.read().games)
    }

    @Test
    fun aDiscThatIsTheGameKeepsItsHistory() {
        synced(path)
        assertEquals(listOf(5), targets(romOf(5, "Sonic", "MK-51000")))
        assertEquals("h", records.read().games[key]?.contentHash)
        assertEquals(setOf(ConflictKey(key)), records.read().conflicts.keys)
    }

    /**
     * Without an ID on both sides, nothing tells a right match of beta.1 from a wrong one. The player is asked, and
     * until then nothing syncs and nothing is forgotten.
     */
    @Test
    fun aDiscOnlyItsSheetTellsAboutIsAskedAbout() {
        val cases =
            listOf(
                sheet(path) to romOf(5, "Crazy Taxi", null),
                sheet(path, titleId = null) to taxi,
                sheet(path, titleId = null) to romOf(5, "Sonic Adventure", null),
            )
        cases.forEach { (file, rom) ->
            synced(path, file)
            val before = records.read()
            val (targets, asks) =
                MatchedGames(stores, scanner().reader).targets(definition, flycast, RommCatalog(listOf(rom)))
            assertEquals(emptyList(), targets)
            assertEquals(listOf(path), asks)
            assertEquals(before, records.read())
        }
        // The answer goes on with what was synced.
        stores.answers.write(MatchAnswers(mapOf(path to 5)))
        assertEquals(listOf(5), targets(romOf(5, "Sonic Adventure", null)))
        assertEquals("h", records.read().games[key]?.contentHash)
    }

    /** Beta.1 didn't read a region in (J), and matched such a file with the American game by its name. */
    @Test
    fun aGameOfAnotherRegionIsLetGo() {
        val name = "/games/Quest (J).chd"
        val usa = romOf(5, "Quest (USA).chd", null).copy(hashes = setOf("other"))
        synced(name, sheet(name, titleId = null))
        assertEquals(emptyList(), targets(usa))
        assertEquals(SyncRecords(), records.read())
        // The very file RomM has is the game, whatever its name says.
        synced(name, sheet(name, titleId = null))
        assertEquals(listOf(5), targets(usa.copy(hashes = setOf("m"))))
        assertEquals(setOf(GameKey(flycast, name)), records.read().games.keys)
    }

    @Test
    fun aLargeFileThatWasNotReadIsNotLetGo() {
        val name = "/games/Blue.chd"
        val unread = sheet(name).copy(hashes = null, size = 90)
        val rom = romOf(5, "Blue Hedgehog", "MK-1")
        assertEquals(false, Matcher.cannotBe(unread, rom))
        assertEquals(true, Matcher.cannotBe(unread.copy(size = 91), rom))
        assertEquals(true, Matcher.cannotBe(unread.copy(hashes = hashes), rom))
    }

    @Test
    fun theGameThePlayerChoseStays() {
        synced(path)
        stores.answers.write(MatchAnswers(mapOf(path to 5)))
        assertEquals(listOf(5), targets(taxi))
        assertEquals(setOf(key), records.read().games.keys)
        // RomM no longer has it: nothing tells that it was wrong.
        stores.answers.write(MatchAnswers())
        assertEquals(emptyList(), targets(romOf(9, "Other", "MK-1")))
        assertEquals(setOf(key), records.read().games.keys)
    }

    @Test
    fun aFileWhoseIdAgreesIsNotLetGo() {
        synced("/games/Sonic.chd")
        val here = GameKey(flycast, "/games/Sonic.chd")
        // RomM's file has changed, so it isn't found now. It can still be the game.
        val renamed = romOf(5, "Blue Hedgehog", null).copy(hashes = setOf("other"))
        assertEquals(emptyList(), targets(renamed))
        assertEquals(setOf(here), records.read().games.keys)
    }

    @Test
    fun aLookBeforeAStartChangesNothing() {
        synced(path)
        assertEquals(emptyList(), targets(taxi, hash = false))
        assertEquals(setOf(key), records.read().games.keys)
    }

    private fun asked(
        rom: CatalogRom,
        vararg names: String,
    ): Pair<List<String>, List<String>> {
        library.write(LibraryIndex(names.map { sheet("/games/$it") }))
        return MatchedGames(stores, scanner().reader)
            .targets(definition, flycast, RommCatalog(listOf(rom)))
            .let { (targets, asks) -> targets.map { File(it.game.path).name } to asks.map { File(it).name } }
    }

    /** Else a device with only the hack would take the saves of the original, and send its own in their place. */
    @Test
    fun aHackOfTheGameRommHasIsAskedAbout() {
        val sonic = romOf(6, "Sonic (USA).chd", "MK-51000").copy(hashes = emptySet())
        listOf("[Hack]", "(Beta)", "(Demo)", "(Proto)").forEach {
            val name = "Sonic (USA) $it.chd"
            assertEquals(emptyList<String>() to listOf(name), asked(sonic, name), it)
        }
        assertEquals(listOf("Sonic [T+Fre].chd") to emptyList(), asked(sonic, "Sonic [T+Fre].chd"))
        val hack = sonic.copy(name = null, fsName = "Sonic [Hack].chd")
        assertEquals(listOf("Sonic (Hack).chd") to emptyList(), asked(hack, "Sonic (Hack).chd"))
        assertEquals(emptyList<String>() to listOf("Sonic.chd"), asked(hack, "Sonic.chd"))
    }

    @Test
    fun aHackNeedsNoQuestionWhenSomethingSurerTells() {
        val sonic = romOf(6, "Sonic (USA).chd", "MK-51000").copy(hashes = emptySet())
        // The original is here, so which of the two syncs is settled by their saves.
        val both = listOf("Sonic (USA).chd", "Sonic (Hack).chd")
        assertEquals(both to emptyList(), asked(sonic, *both.toTypedArray()))
        // It is the very file RomM has.
        assertEquals(listOf("A (Hack).chd") to emptyList(), asked(sonic.copy(hashes = setOf("m")), "A (Hack).chd"))
        stores.answers.write(MatchAnswers(mapOf("/games/Sonic (Hack).chd" to 6)))
        assertEquals(listOf("Sonic (Hack).chd") to emptyList(), asked(sonic, "Sonic (Hack).chd"))
    }
}
