package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlin.test.Test
import kotlin.test.assertEquals

class CardSavesTest {
    private val save = CardSave("ra", "gpgx", "segacd", "LUNAR______")
    private val card = "saves/Genesis Plus GX/scd_U.brm"
    private val synced = GameRecord(7, snapshot = listOf(card, "x.state").associateWith { FileEntry(it, false, 1, 1) })

    @Test
    fun anAnswerMovesTheSaveAndLooksAtBothGamesAgain() {
        val start =
            SyncRecords(listOf("/a", "/b", "/c").associate { GameKey("ra", it) to synced })
                .withUnclaimed("ra", "gpgx", "segacd", listOf(save.name, save.name, "OTHER"))
        val first = start.withClaim(save, "/a")
        assertEquals(listOf(CardSave("ra", "gpgx", "segacd", "OTHER")), first.unclaimed)
        assertEquals(listOf(save.name), first.claimedBy("ra", "gpgx", "/a"))
        assertEquals(emptyList(), first.claimedBy("ra", "picodrive", "/a"))
        assertEquals(
            setOf("x.state"),
            first.games
                .getValue(GameKey("ra", "/a"))
                .snapshot.keys,
        )
        assertEquals(synced, first.games.getValue(GameKey("ra", "/b")))

        val moved = first.copy(games = start.games).withClaim(save, "/b")
        assertEquals(emptyList(), moved.claimedBy("ra", "gpgx", "/a"))
        assertEquals(listOf(save.name), moved.claimedBy("ra", "gpgx", "/b"))
        assertEquals(
            listOf(1, 1, 2),
            listOf("/a", "/b", "/c").map {
                moved.games
                    .getValue(GameKey("ra", it))
                    .snapshot.size
            },
        )
    }

    @Test
    fun aSaveOfNoneOfTheGamesIsNotAskedAboutAgain() {
        val told = SyncRecords().withUnclaimed("ra", "gpgx", "segacd", listOf(save.name)).withClaim(save, null)
        assertEquals(told, told.withUnclaimed("ra", "gpgx", "segacd", listOf(save.name)))
        val dreamcast = told.withUnclaimed("ra", "gpgx", "dreamcast", listOf("SONIC"))
        assertEquals(dreamcast.unclaimed, dreamcast.withUnclaimed("ra", "gpgx", "segacd", emptyList()).unclaimed)
    }

    @Test
    fun onlyWatchedEmulatorsAsk() {
        val asked = SyncRecords().withUnclaimed("ra", "gpgx", "segacd", listOf(save.name))
        assertEquals(listOf(save), asked.askingFor(setOf("ra")).unclaimed)
        assertEquals(emptyList(), asked.askingFor(emptySet()).unclaimed)
    }

    @Test
    fun theGameLastPlayedComesFirst() {
        val games =
            listOf(
                "/b.chd",
                "/a.chd",
                "/z.chd",
                "/saturn.chd",
            ).map { LocalGame(it, 1, 1, "segacd", null, null) }
        val all = games.dropLast(1) + games.last().copy(platform = "saturn")
        val records =
            SyncRecords(
                games = mapOf(GameKey("ra", "/z.chd") to synced.copy(layout = "gpgx")),
                lastPlayed = mapOf("ra" to listOf("/other", "/z.chd")),
                withoutSave =
                    listOf("/a.chd", "/b.chd", "/saturn.chd").associate { GameKey("ra", it) to "gpgx" } +
                        (GameKey("ra", "/pico.chd") to "picodrive"),
            )
        assertEquals(listOf("/z.chd", "/a.chd", "/b.chd"), records.ownersFor(save, all).map { it.path })
    }

    /** Two cores of one system have a card each. */
    @Test
    fun anotherCoresCardKeepsItsQuestions() {
        val both =
            SyncRecords()
                .withUnclaimed(
                    "ra",
                    "gpgx",
                    "segacd",
                    listOf("A"),
                ).withUnclaimed("ra", "picodrive", "segacd", listOf("B"))
        assertEquals(listOf("A", "B"), both.unclaimed.map { it.name })
        val more = both.withUnclaimed("ra", "gpgx", "segacd", listOf("C", "A"), more = true)
        assertEquals(listOf("A", "B", "C"), more.unclaimed.map { it.name })
    }

    @Test
    fun anAnswerThatBacksNothingUpStaysInSight() {
        val synced = SyncRecords(mapOf(GameKey("ra", "/a") to synced))
        assertEquals(emptyList(), synced.withClaim(save, "/a").idleClaims)
        assertEquals(listOf(save), synced.withClaim(save, "/b").idleClaims)
        assertEquals(listOf(save), synced.withClaim(save, null).idleClaims)
    }
}
