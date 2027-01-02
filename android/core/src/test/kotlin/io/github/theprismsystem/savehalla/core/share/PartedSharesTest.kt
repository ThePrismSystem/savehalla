package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Emulators that an earlier version kept the same, with the definitions as they ship. */
class PartedSharesTest : ShareFixture() {
    private val shipped = DefinitionLoader.loadAll()
    private val byPackage = shipped.flatMap { definition -> definition.packages.map { it to definition } }

    private fun sharerOf(all: List<EmulatorDefinition>) =
        SaveSharer(shared, records, { settings }, { all }, tools, exchange)

    private fun seeded(vararg pkgs: String): ShareRecords {
        val members = pkgs.associateWith { Member("h", emptyMap(), 1) }
        val question = ShareQuestion(pkgs.associateWith { ShareChoice("h", 0) })
        return ShareRecords(
            mapOf(FF7 to SharedSave("h", 1, members)),
            mapOf(FF7 to question),
            mapOf(FF7 to ShareAnswer(pkgs.first(), "h")),
        )
    }

    /** What is known of a game in both of [pkgs] after a run that can't look into either. */
    private fun afterARun(vararg pkgs: String): ShareRecords {
        gone += pkgs
        settings = settings.copy(watched = pkgs.toSet())
        shared.write(seeded(*pkgs))
        runBlocking { sharerOf(shipped).run() }
        return shared.read()
    }

    @Test
    fun onlyTheXboxEmulatorsArePartedOfAllPairs() {
        val xbox = setOf("hakux", "x1-box")
        val parted = mutableSetOf<Set<String>>()
        var pairs = 0
        byPackage.forEachIndexed { i, (pkg, one) ->
            byPackage.drop(i + 1).filter { (_, other) -> one.platforms.any(other.platforms::contains) }.forEach {
                pairs++
                val now = afterARun(pkg, it.first)
                if (now.parted.isEmpty()) {
                    assertEquals(seeded(pkg, it.first).copy(failures = now.failures), now, "$pkg and ${it.first}")
                } else {
                    parted += setOf(one.id, it.second.id)
                }
            }
        }
        assertTrue(pairs > 100, "$pairs")
        assertEquals(setOf(xbox), parted)
    }

    /** Lemuroid's own layout isn't the one of its PlayStation core. */
    @Test
    fun lemuroidAndDuckStationStayTheSame() =
        runTest {
            val named = { id: String, pkg: String -> shipped.single { it.id == id }.copy(packages = listOf(pkg)) }
            val sharer = sharerOf(listOf(named("duckstation", DUCK), named("lemuroid", ARMS)))
            layoutOfArms = "pcsx_rearmed"
            settings = settings.copy(watched = setOf(DUCK, ARMS))
            play(DUCK, "one")
            sharer.run()
            sharer.run()
            assertEquals(listOf("one", "one"), saves().take(2))
            assertEquals(setOf(DUCK, ARMS), shared.read().sharing(FF7))
            assertEquals(emptyMap(), shared.read().parted)
            play(ARMS, "two")
            sharer.run()
            assertEquals(listOf("two", "two"), saves().take(2))
            play(DUCK, "three")
            play(ARMS, "four")
            assertEquals(setOf(FF7), sharer.run().asks)
            val asked = shared.read().questions.getValue(FF7)
            sharer.answer(
                FF7,
                DUCK,
                asked.choices.getValue(DUCK).hash,
                asked.choices.values
                    .map { it.hash }
                    .toSet(),
            )
            sharer.run()
            assertEquals(listOf("three", "three"), saves().take(2))
        }
}
