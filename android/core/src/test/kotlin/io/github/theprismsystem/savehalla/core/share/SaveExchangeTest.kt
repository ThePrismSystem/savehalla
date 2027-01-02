package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.core.sync.PullRunner
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SaveExchangeTest : ShareFixture() {
    @Test
    fun copiesTheSaveAndKeepsTheOldOne() =
        runTest {
            play(DUCK, "far")
            play(ARMS, "early")
            assertEquals(mapOf(ARMS to CopyOutcome.Copied), exchange.copy(FF7, DUCK, listOf(ARMS)))
            assertEquals(listOf("far", "far", null), saves())
            assertEquals("early", File(safety.of(FF7).single().folder, "FF7.sav").readText())
            // The next sync sends it as the newest.
            assertTrue(
                records
                    .read()
                    .games
                    .getValue(GameKey(ARMS, FF7))
                    .putBackHere,
            )
            assertFalse(File(temp.root, "units").exists())
        }

    @Test
    fun anOpenEmulatorIsLeftAlone() =
        runTest {
            play(DUCK, "far")
            play(ARMS, "early")
            open += ARMS
            assertEquals(
                mapOf(ARMS to CopyOutcome.Open, RETRO to CopyOutcome.Copied),
                exchange.copy(FF7, DUCK, listOf(ARMS, RETRO)),
            )
            open += DUCK
            open -= ARMS
            assertEquals(mapOf(ARMS to CopyOutcome.NoSave), exchange.copy(FF7, DUCK, listOf(ARMS)))
            assertEquals(listOf("far", "early", "far"), saves())
        }

    @Test
    fun aTargetThatFailsDoesNotStopTheOthers() =
        runTest {
            play(DUCK, "far")
            play(ARMS, "early")
            refusing += ARMS
            val outcomes = exchange.copy(FF7, DUCK, listOf(ARMS, RETRO))
            assertIs<CopyOutcome.Failed>(outcomes[ARMS])
            assertEquals(listOf("far", "early", "far"), saves())
            refusing.clear()
            gone += ARMS
            assertIs<CopyOutcome.Failed>(exchange.copy(FF7, DUCK, listOf(ARMS))[ARMS])
            gone += DUCK
            assertIs<CopyOutcome.Failed>(exchange.copy(FF7, DUCK, listOf(RETRO))[RETRO])
        }

    @Test
    fun aGameTheEmulatorDoesNotKnowFails() =
        runTest {
            play(DUCK, "far")
            val unit = SharedUnit(file(DUCK, FF7), "FF7.sav", "h", "duckstation")
            assertIs<CopyOutcome.Failed>(side(ARMS).give(mapOf("/games/other.chd" to unit)).values.single())
            assertEquals(mapOf(ARMS to CopyOutcome.NoSave), exchange.copy("/games/other.chd", DUCK, listOf(ARMS)))
        }

    /** To play the game once, as for one without a save, would be the wrong advice. */
    @Test
    fun aGameWhoseLastRestoreStoppedPartwayWaitsForIt() =
        runTest {
            play(DUCK, "far")
            records.update { it.copy(pendingPutBacks = mapOf(GameKey(ARMS, FF7) to "/safety/1")) }
            val incomplete = CopyOutcome.Failed(PullRunner.INCOMPLETE)
            assertEquals(mapOf(ARMS to incomplete), exchange.copy(FF7, DUCK, listOf(ARMS)))
            assertEquals(mapOf(DUCK to incomplete), exchange.copy(FF7, ARMS, listOf(DUCK)))
            assertEquals("far", file(DUCK, FF7).readText())
        }

    @Test
    fun aSaveThatAnotherEmulatorLeftHalfRestoredIsNotCopied() =
        runTest {
            play(DUCK, "half")
            play(ARMS, "early")
            halfRestored[DUCK] = setOf(FF7)
            val incomplete = CopyOutcome.Failed(PullRunner.INCOMPLETE)
            assertEquals(mapOf(ARMS to incomplete), exchange.copy(FF7, DUCK, listOf(ARMS)))
            assertEquals(mapOf(DUCK to incomplete), exchange.copy(FF7, ARMS, listOf(DUCK)))
            assertEquals(listOf("half", "early", null), saves())
        }

    @Test
    fun aSingleCopyIsSentUnlessBothShareTheirSavesInRomm() =
        runTest {
            play(DUCK, "one")
            sent(DUCK)
            exchange.copy(FF7, DUCK, listOf(ARMS))
            assertTrue(record(ARMS).putBackHere)
            layoutOfArms = "duckstation"
            exchange.copy(FF7, DUCK, listOf(ARMS))
            assertTrue(record(ARMS).putBackHere)
            settings = settings.copy(mode = SyncMode.TWO_WAY)
            exchange.copy(FF7, DUCK, listOf(ARMS))
            assertFalse(record(ARMS).putBackHere)
        }

    @Test
    fun anEmulatorThatOpensDuringTheCopyKeepsItsSave() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "mine")
            looks[ARMS] = 1
            assertEquals(mapOf(ARMS to CopyOutcome.Open), exchange.copy(FF7, DUCK, listOf(ARMS)))
            assertEquals("mine", file(ARMS, FF7).readText())
            // Half a save of the source can't be told from a whole one.
            looks.clear()
            looks[DUCK] = 1
            assertEquals(mapOf(ARMS to CopyOutcome.NoSave), exchange.copy(FF7, DUCK, listOf(ARMS)))
            assertEquals("mine", file(ARMS, FF7).readText())
        }

    @Test
    fun aRunLeavesOutAnEmulatorThatOpensWhileItIsRead() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "mine")
            looks[ARMS] = 1
            assertEquals(setOf(RETRO), sharer.run().changed)
            assertEquals(listOf("one", "mine", "one"), saves())
        }

    @Test
    fun aGameWithoutAnIdIsNotCopied() =
        runTest {
            play(DUCK, "one")
            withoutId += DUCK
            assertEquals(mapOf(ARMS to CopyOutcome.NoSave), exchange.copy(FF7, DUCK, listOf(ARMS)))
            withoutId -= DUCK
            withoutId += ARMS
            assertIs<CopyOutcome.Failed>(exchange.copy(FF7, DUCK, listOf(ARMS)).getValue(ARMS))
            assertFalse(file(ARMS, FF7).exists())
        }

    @Test
    fun aSaveThatChangedSinceItWasSeenIsNotReplaced() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "mine")
            stale += ARMS
            assertEquals(CopyOutcome.Changed, exchange.copy(FF7, DUCK, listOf(ARMS)).getValue(ARMS))
            assertEquals("mine", file(ARMS, FF7).readText())
        }

    @Test
    fun eachEndOfARestoreIsTold() {
        assertEquals(CopyOutcome.Failed("busy"), PullOutcome.Retry("busy").toCopy())
        assertEquals(CopyOutcome.Failed(PullRunner.INCOMPLETE), PullOutcome.Incomplete.toCopy())
        val texts =
            listOf(PullOutcome.Conflict, PullOutcome.SignedOut).map { it.toCopy() }
        assertEquals(setOf<CopyOutcome>(CopyOutcome.Changed), texts.toSet())
        assertIs<CopyOutcome.Failed>(PullOutcome.NeedsProfile(emptyList()).toCopy())
    }

    @Test
    fun aSaveOfAnotherFormatIsRefused() =
        runTest {
            play(DUCK, "one")
            layoutOfArms = "a core of its own"
            assertIs<CopyOutcome.Failed>(exchange.copy(FF7, DUCK, listOf(ARMS)).getValue(ARMS))
            assertFalse(file(ARMS, FF7).exists())
        }

    @Test
    fun anEmulatorWithoutTheGameIsToldSo() =
        runTest {
            play(DUCK, "one")
            games = emptyList()
            assertEquals(mapOf(ARMS to CopyOutcome.NoSave), exchange.copy(FF7, DUCK, listOf(ARMS)))
            val unit = SharedUnit(file(DUCK, FF7), "FF7.sav", "h", "duckstation")
            assertIs<CopyOutcome.Failed>(side(ARMS).give(mapOf(FF7 to unit)).getValue(FF7))
        }

    @Test
    fun aSaveThatCannotBeReadToCopySaysWhy() =
        runTest {
            play(DUCK, "locked")
            assertEquals(mapOf(ARMS to CopyOutcome.Failed("IO: locked")), exchange.copy(FF7, DUCK, listOf(ARMS)))
            problems[DUCK] = "the card is damaged"
            val why = exchange.copy(FF7, DUCK, listOf(ARMS))
            assertEquals(mapOf(ARMS to CopyOutcome.Failed("the card is damaged")), why)
        }

    @Test
    fun anEmulatorWhoseFoldersCannotBeReadSaysWhy() =
        runTest {
            play(DUCK, "one")
            problems[ARMS] = "the card is damaged"
            val why = exchange.copy(FF7, DUCK, listOf(ARMS))
            assertEquals(mapOf(ARMS to CopyOutcome.Failed("the card is damaged")), why)
        }

    /** The first copy makes the card, and the second must find the first one's save on it. */
    @Test
    fun twoGamesGoToACardThatTheFirstOneMakes() =
        runTest {
            games = listOf(FF7, CRASH)
            onCard += ARMS
            play(DUCK, "one")
            play(DUCK, "two", CRASH)
            val units = side(DUCK).take(games, File(temp.root, "units")).units
            assertEquals(setOf(CopyOutcome.Copied), side(ARMS).give(units).values.toSet())
            assertEquals(mapOf("FF7" to "one", "Crash" to "two"), cardOf(ARMS))
        }
}
