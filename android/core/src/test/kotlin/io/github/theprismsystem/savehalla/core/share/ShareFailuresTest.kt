package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.withGame
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/** How a run tells of copies that fail, and what it leaves alone. */
class ShareFailuresTest : ShareFixture() {
    private fun failures() = shared.read().failures[FF7].orEmpty()

    @Test
    fun aCopyThatFailsIsToldUntilOneWorks() =
        runTest {
            play(DUCK, "one")
            refusing += ARMS
            sharer.run()
            assertEquals(setOf(ARMS), failures().keys)
            assertContains(failures().getValue(ARMS), "full")
            // While it is open, nothing new is known.
            open += ARMS
            sharer.run()
            assertEquals(setOf(ARMS), failures().keys)
            open.clear()
            refusing.clear()
            sharer.run()
            assertEquals(emptyMap(), failures())
            assertEquals("one", file(ARMS, FF7).readText())
        }

    @Test
    fun anEmulatorWhoseSavesCannotBeReadIsToldForItsGames() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            play(ARMS, "locked")
            sharer.run()
            assertEquals(mapOf(ARMS to "IO: locked"), failures())
            play(ARMS, "one")
            problems[ARMS] = "the card is damaged"
            failing[RETRO] = "no folder"
            sharer.run()
            assertEquals(mapOf(ARMS to "the card is damaged", RETRO to "no folder"), failures())
            problems.clear()
            failing.clear()
            // The Status screen tells of a helper that stopped.
            gone += ARMS
            sharer.run()
            assertEquals(mapOf(ARMS to "the card is damaged"), failures())
            gone.clear()
            sharer.run()
            assertEquals(emptyMap(), failures())
        }

    @Test
    fun aGameKeptApartHasNoFailures() =
        runTest {
            play(DUCK, "one")
            refusing += ARMS
            sharer.run()
            settings = settings.copy(sameSaves = SameSaves(all = true).with(FF7, false))
            sharer.run()
            assertEquals(emptyMap(), failures())
        }

    @Test
    fun aSaveMadeAfterTheLookIsNotReplaced() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            play(DUCK, "two")
            var looks = 0
            afterLook = { if (it == ARMS && looks++ == 0) play(ARMS, "played meanwhile") }
            assertEquals(setOf(RETRO), sharer.run().changed)
            afterLook = {}
            assertEquals(listOf("two", "played meanwhile", "two"), saves())
            assertEquals(emptyMap(), failures())
            sharer.run()
            assertEquals(setOf(FF7), shared.read().questions.keys)
        }

    @Test
    fun twoGamesReachOneCardInOneRun() =
        runTest {
            games = listOf(FF7, CRASH)
            onCard += ARMS
            play(DUCK, "one")
            play(DUCK, "crash", CRASH)
            sharer.run()
            assertEquals(mapOf("FF7" to "one", "Crash" to "crash"), cardOf(ARMS))
            assertEquals(emptyMap(), shared.read().failures)
            play(DUCK, "two")
            play(DUCK, "crash 2", CRASH)
            sharer.run()
            assertEquals(mapOf("FF7" to "two", "Crash" to "crash 2"), cardOf(ARMS))
        }

    @Test
    fun anEmulatorThatIsTurnedOffHoldsNothingUp() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            open += ARMS
            play(DUCK, "two")
            sharer.run()
            open.clear()
            settings = settings.copy(watched = setOf(DUCK, ARMS))
            file(DUCK, FF7).delete()
            play(ARMS, "mine")
            sharer.run()
            assertEquals("mine", file(DUCK, FF7).readText())
        }

    @Test
    fun aSaveThatCameFromRommIsTheSharedOne() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            open += ARMS
            play(DUCK, "two")
            sent(DUCK)
            sharer.run()
            open.clear()
            // The popup at the start put RomM's save there. Its format gives it a hash of its own.
            rewriting += root(ARMS).path
            play(ARMS, "two")
            sent(ARMS)
            listOf(DUCK, ARMS).forEach { pkg ->
                records.update { all ->
                    all.withGame(FF7, 1, pkg) {
                        val files = glance(pkg).plan.entries.getValue(FF7)
                        it.copy(snapshot = files, putBackHere = false, copyOf = null)
                    }
                }
            }
            sharer.run()
            assertEquals(emptyMap(), shared.read().questions)
            assertEquals(setOf(DUCK, ARMS, RETRO), shared.read().sharing(FF7))
            play(ARMS, "three")
            sharer.run()
            assertEquals(listOf("three", "three", "three"), saves())
        }

    @Test
    fun aGameThatWaitsForItsPutBackIsLeftAlone() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "half a restore")
            records.update { it.copy(pendingPutBacks = mapOf(GameKey(ARMS, FF7) to "/safety/1")) }
            sharer.run()
            assertEquals(listOf("one", "half a restore", "one"), saves())
            assertEquals(emptyMap(), shared.read().questions)
        }

    @Test
    fun whatIsNoFaultOfAnEmulatorIsNotToldOfIt() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            failing[ARMS] = SIGNED_OUT
            withoutId += RETRO
            play(RETRO, "two")
            sharer.run()
            assertEquals(emptyMap(), failures())
            assertEquals(listOf("one", "one", "two"), saves())
        }

    @Test
    fun copiesFromTwoEmulatorsToOneAreAllTold() =
        runTest {
            games = listOf(FF7, CRASH)
            refusing += ARMS
            play(DUCK, "one")
            play(RETRO, "crash", CRASH)
            sharer.run()
            assertEquals(setOf(FF7, CRASH), shared.read().failures.keys)
            refusing.clear()
            sharer.run()
            assertEquals(emptyMap(), shared.read().failures)
            assertEquals(listOf("one", "one", "one"), saves())
            assertEquals(listOf("crash", "crash", "crash"), saves(CRASH))
        }

    /** Without a network, a copy waits for its source to send it, and RomM still has the save before it. */
    @Test
    fun aSaveFromBeforeIsNotTakenForTheSharedOne() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            layouts.keys.forEach { pkg ->
                records.update { all ->
                    all.withGame(FF7, 1, pkg) {
                        it.copy(
                            contentHash = "one in RomM",
                            slot = "autosave",
                            snapshot = glance(pkg).plan.entries.getValue(FF7),
                            putBackHere = false,
                            copyOf = null,
                        )
                    }
                }
            }
            open += RETRO
            unsent += DUCK
            play(DUCK, "two")
            sharer.run()
            open.clear()
            open += DUCK
            sharer.run()
            assertEquals(listOf("two", "two", "two"), saves())
        }

    @Test
    fun aCardGetsSavesFromTwoEmulatorsInOneRun() =
        runTest {
            games = listOf(FF7, CRASH)
            onCard += ARMS
            play(DUCK, "one")
            play(RETRO, "crash", CRASH)
            sharer.run()
            play(DUCK, "two")
            play(RETRO, "crash 2", CRASH)
            sharer.run()
            assertEquals(mapOf("FF7" to "two", "Crash" to "crash 2"), cardOf(ARMS))
        }

    @Test
    fun aFailureEndsWithTheLastPartner() =
        runTest {
            play(DUCK, "one")
            refusing += ARMS
            sharer.run()
            assertEquals(setOf(ARMS), failures().keys)
            settings = settings.copy(watched = setOf(ARMS))
            sharer.run()
            assertEquals(emptyMap(), failures())
        }
}
