package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlin.test.Test
import kotlin.test.assertEquals

class CardSavesTest {
    private val save = CardSave("ra", "segacd", "LUNAR______")
    private val card = "saves/Genesis Plus GX/scd_U.brm"
    private val synced = GameRecord(7, snapshot = listOf(card, "x.state").associateWith { FileEntry(it, false, 1, 1) })

    @Test
    fun anAnswerMovesTheSaveAndLooksAtBothGamesAgain() {
        val start =
            SyncRecords(listOf("/a", "/b", "/c").associate { GameKey("ra", it) to synced })
                .withUnclaimed("ra", "segacd", listOf(save.name, save.name, "OTHER"))
        val first = start.withClaim(save, "/a")
        assertEquals(listOf(CardSave("ra", "segacd", "OTHER")), first.unclaimed)
        assertEquals(listOf(save.name), first.claimedBy("ra", "segacd", "/a"))
        assertEquals(emptyList(), first.claimedBy("ra", "saturn", "/a"))
        assertEquals(
            setOf("x.state"),
            first.games
                .getValue(GameKey("ra", "/a"))
                .snapshot.keys,
        )
        assertEquals(synced, first.games.getValue(GameKey("ra", "/b")))

        val moved = first.copy(games = start.games).withClaim(save, "/b")
        assertEquals(emptyList(), moved.claimedBy("ra", "segacd", "/a"))
        assertEquals(listOf(save.name), moved.claimedBy("ra", "segacd", "/b"))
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
        val told = SyncRecords().withUnclaimed("ra", "segacd", listOf(save.name)).withClaim(save, null)
        assertEquals(told, told.withUnclaimed("ra", "segacd", listOf(save.name)))
        val dreamcast = told.withUnclaimed("ra", "dreamcast", listOf("SONIC"))
        assertEquals(dreamcast.unclaimed, dreamcast.withUnclaimed("ra", "segacd", emptyList()).unclaimed)
    }

    @Test
    fun onlyWatchedEmulatorsAsk() {
        val asked = SyncRecords().withUnclaimed("ra", "segacd", listOf(save.name))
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
        val records = SyncRecords(lastPlayed = mapOf("ra" to listOf("/other", "/z.chd")))
        assertEquals(listOf("/z.chd", "/a.chd", "/b.chd"), records.ownersFor(save, all).map { it.path })
    }
}
