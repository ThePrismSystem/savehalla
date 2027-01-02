package io.github.theprismsystem.savehalla.core.launch

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.entry
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gale
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LaunchCheckTest {
    private val pkg = "org.dolphinemu.dolphinemu"
    private var saves = listOf<RommSave>()
    private var slowMs = 0L
    private var failure: Exception? = null
    private val asked = mutableListOf<Pair<List<Int>, String>>()

    private val source =
        object : SaveSource {
            override suspend fun saves(
                romIds: List<Int>,
                slot: String,
                deviceId: String,
            ): List<RommSave> {
                asked += romIds to slot
                delay(slowMs)
                failure?.let { throw it }
                return saves.filter { it.romId in romIds }
            }

            override suspend fun states(romIds: List<Int>) = emptyList<RommState>()

            override suspend fun downloadSave(
                id: Int,
                deviceId: String,
                into: File,
            ) = Unit

            override suspend fun downloadState(
                id: Int,
                into: File,
            ) = Unit
        }

    /** GSHE's save as recorded at the last sync with [hash], and GALE without a save on the device. */
    private var records =
        SyncRecords().withGame(gshe.game.path, 1, pkg) {
            GameRecord(1, mapOf(gci(gshe) to entry(gci(gshe))), "synced", 1, slot = "autosave")
        }
    private var changed = false
    private val glances = mutableListOf<String>()

    private fun glance(asked: String): List<LaunchGlance> {
        glances += asked
        val entries = mapOf(gci(gshe) to entry(gci(gshe), mtime = if (changed) 2 else 1))
        val plan =
            BackupPlan(
                collect = if (changed) listOf(gshe) else emptyList(),
                states = emptyList(),
                entries = mapOf(gshe.game.path to entries, gale.game.path to emptyMap()),
            )
        val seen = LaunchGlance(EmulatorRun(pkg, dolphin, "/root", emptyList(), emptyMap()), listOf(gshe, gale), plan)
        return if (asked == pkg) listOf(seen) else emptyList()
    }

    private val check = LaunchCheck(source, { records }, ::glance)

    private fun save(
        romId: Int,
        hash: String,
        layout: String = "dolphin_standalone",
    ) = RommSave(70 + romId, "save.zip", "autosave", "2026-12-23T10:00:00", hash, romId, layout, "dev-2")

    @Test
    fun nothingNewerResumes() =
        runTest {
            saves = listOf(save(1, "synced"))
            assertEquals(LaunchDecision.Resume, check.check(pkg, "dev-1"))
        }

    @Test
    fun secondPackageOfTheSameGameResumes() =
        runTest {
            records = records.withGame(gshe.game.path, 1, "com.joeyos.dolphinemu") { it.copy(contentHash = "other") }
            saves = listOf(save(1, "synced"))
            assertEquals(LaunchDecision.Resume, check.check(pkg, "dev-1"))
        }

    @Test
    fun newerInRommIsOffered() =
        runTest {
            val synced = save(1, "synced").copy(id = 61, updatedAt = "2026-12-23T09:00:00")
            saves = listOf(synced, save(1, "theirs"), save(2, "gale"))
            assertEquals(
                LaunchDecision.Offer(
                    listOf(
                        LaunchOffer(gshe, save(1, "theirs"), false, mapOf(gci(gshe) to entry(gci(gshe)))),
                        LaunchOffer(gale, save(2, "gale"), false),
                    ),
                ),
                check.check(pkg, "dev-1"),
            )
        }

    /** The second disc, a game of its own in RomM. */
    private val second = gshe.copy(game = gshe.game.copy(path = "/g/disc2.iso"), romId = 3)

    private fun checkDiscs(
        known: SyncRecords,
        entries: Map<String, FileEntry>,
    ): LaunchCheck {
        val plan =
            BackupPlan(emptyList(), emptyList(), mapOf(gshe.game.path to entries, second.game.path to entries))
        val run = EmulatorRun(pkg, dolphin, "/root", emptyList(), emptyMap())
        return LaunchCheck(source, { known }, { listOf(LaunchGlance(run, listOf(gshe, second), plan)) })
    }

    private suspend fun LaunchCheck.offered() =
        (check(pkg, "dev-1") as? LaunchDecision.Offer)?.games.orEmpty().map { it.target to it.conflict }

    @Test
    fun anOlderSaveOfTheOtherDiscIsNotOffered() =
        runTest {
            val newest = save(1, "hour 40").copy(updatedAt = "2026-12-24T10:00:00")
            saves = listOf(save(1, "hour 2"), newest, save(3, "hour 2"))
            assertEquals(listOf(gshe to false), checkDiscs(SyncRecords(), emptyMap()).offered())
        }

    @Test
    fun aSaveThatMayBeOlderThanTheOtherDiscsIsAConflict() =
        runTest {
            val here = mapOf(gci(gshe) to entry(gci(gshe)))
            val known =
                SyncRecords()
                    .withGame(gshe.game.path, 1, pkg) {
                        GameRecord(1, here, "hour 40", slot = "autosave", syncedSaveAt = "2026-12-24T10:00:00")
                    }.withGame(second.game.path, 3, pkg) {
                        GameRecord(3, here, "hour 2", slot = "autosave", syncedSaveAt = "2026-12-22T10:00:00")
                    }
            saves = listOf(save(1, "hour 40"), save(3, "another"))
            assertEquals(listOf(second to true), checkDiscs(known, here).offered())
        }

    @Test
    fun theDateOfACardThatGamesShareIsNotShown() =
        runTest {
            val card = "GC/MemoryCardA.USA.raw"
            saves = listOf(save(1, "theirs"))
            val offer =
                checkDiscs(
                    SyncRecords(),
                    mapOf(card to entry(card)),
                ).check(pkg, "dev-1") as LaunchDecision.Offer
            assertEquals(null, offer.games.single().hereMs)
        }

    @Test
    fun aGameThatCanBeAnotherInRommIsNotOffered() =
        runTest {
            saves = listOf(save(1, "theirs"), save(2, "gale"))
            val asked = mutableListOf<Set<Int>>()
            var isSame = false
            val sameGames: suspend (Set<Int>) -> Boolean = {
                asked += it
                isSame
            }
            val offered = { decision: LaunchDecision -> (decision as LaunchDecision.Offer).games.map { it.target } }
            assertEquals(listOf(gale), offered(check.check(pkg, "dev-1", sameGames)))
            isSame = true
            assertEquals(listOf(gshe, gale), offered(check.check(pkg, "dev-1", sameGames)))
            assertEquals(listOf(setOf(1), setOf(1)), asked)
        }

    @Test
    fun changedOnBothSidesIsAnOfferedConflict() =
        runTest {
            changed = true
            saves = listOf(save(1, "theirs"))
            assertEquals(
                LaunchDecision.Offer(
                    listOf(
                        LaunchOffer(
                            gshe,
                            save(1, "theirs"),
                            conflict = true,
                            local = mapOf(gci(gshe) to entry(gci(gshe), mtime = 2)),
                        ),
                    ),
                ),
                check.check(pkg, "dev-1"),
            )
        }

    @Test
    fun questionAboutTheSaveLastSyncedWaitsForTheSync() =
        runTest {
            // The device's save is a new one, but RomM has nothing newer to offer.
            changed = true
            records =
                records.withGame(gshe.game.path, 1, pkg) { it.copy(contentHash = "synced", saveMissing = true) }
            saves = listOf(save(1, "synced"))
            assertEquals(LaunchDecision.Resume, check.check(pkg, "dev-1"))
        }

    @Test
    fun slowRommResumesWithinTheBudget() =
        runTest {
            saves = listOf(save(1, "theirs"))
            slowMs = 5_000
            assertEquals(LaunchDecision.Resume, check.check(pkg, "dev-1"))
            assertEquals(LaunchCheck.BUDGET_MS, currentTime)
        }

    @Test
    fun slowCheckSaysHowLongTheWalkTook() =
        runTest {
            val logs = mutableListOf<String>()
            val timed = LaunchCheck(source, { records }, ::glance, log = { logs += it }, now = { currentTime })
            saves = listOf(save(1, "theirs"))
            slowMs = 5_000
            assertEquals(LaunchDecision.Resume, timed.check(pkg, "dev-1"))
            assertEquals(listOf("The launch check of $pkg gave up after 2000 ms; the walk took 0 ms"), logs)
            failure = RommException.Unreachable(IOException("down"))
            slowMs = 0
            timed.check(pkg, "dev-1")
            assertTrue("RomM can't be reached" in logs.last(), logs.last())
        }

    @Test
    fun slowWalkSaysItHadntFinished() =
        runTest {
            val logs = mutableListOf<String>()
            val slow: suspend (String) -> List<LaunchGlance> = {
                delay(5_000)
                glance(it)
            }
            val timed = LaunchCheck(source, { records }, slow, log = { logs += it }, now = { currentTime })
            assertEquals(LaunchDecision.Resume, timed.check(pkg, "dev-1"))
            assertEquals(listOf("The launch check of $pkg gave up after 2000 ms; the walk hadn't finished"), logs)
        }

    @Test
    fun unreachableRommResumes() =
        runTest {
            failure = RommException.Unreachable(IOException("down"))
            assertEquals(LaunchDecision.Resume, check.check(pkg, "dev-1"))
            failure = HelperGone()
            assertEquals(LaunchDecision.Resume, check.check(pkg, "dev-1"))
        }

    @Test
    fun onlyThatEmulatorsGamesAreChecked() =
        runTest {
            saves = listOf(save(1, "theirs", layout = "duckstation"))
            assertEquals(LaunchDecision.Resume, check.check(pkg, "dev-1"))
            assertEquals(listOf(pkg), glances)
            assertEquals(LaunchDecision.Resume, check.check("dev.eden.eden_emulator", "dev-1"))
            assertEquals(1, asked.size)
        }

    @Test
    fun oneListingForAllTheGames() =
        runTest {
            check.check(pkg, "dev-1")
            assertEquals(listOf(listOf(1, 2) to "autosave"), asked)
        }
}
