package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.LaunchGlances
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.PullEnvironment
import io.github.theprismsystem.savehalla.core.sync.PullRunner
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SafetyCopies
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val FF7 = "/games/FF7.chd"
private const val CRASH = "/games/Crash.chd"
private const val DUCK = "org.duck"
private const val ARMS = "org.arms"
private const val RETRO = "org.retro"

/** Three PlayStation emulators, each with its saves as `<game>.sav` in a folder of its own. */
class SaveSharerTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val layouts = mapOf(DUCK to "duckstation", ARMS to "armsx1", RETRO to "swanstation")
    private val definitions =
        layouts.map { (pkg, layout) ->
            EmulatorDefinition(pkg, pkg, listOf(pkg), layout, listOf("psx"), emptyMap(), emptyList())
        }
    private var settings =
        Settings(
            serverUrl = "https://romm.example",
            deviceId = "dev-1",
            backupStarted = true,
            watched = layouts.keys,
            sameSaves = SameSaves(all = true),
        )
    private val records by lazy { store("records.json", SyncRecords.serializer()) { SyncRecords() } }
    private val shared by lazy { store("share.json", ShareRecords.serializer()) { ShareRecords() } }
    private val safety by lazy { SafetyCopies(File(temp.root, "safety"), { 5 }) }
    private val open = mutableSetOf<String>()
    private val gone = mutableSetOf<String>()

    /** Told of each restore before it writes, by package. */
    private var beforeWrite: (String) -> Unit = {}
    private val refusing = mutableSetOf<String>()

    /** The emulators whose saves are still to go to RomM. */
    private val unsent = mutableSetOf<String>()

    /** The save folders whose format gives a save a hash of its own. */
    private val rewriting = mutableSetOf<String>()
    private val sessions = mutableListOf<String>()
    private var collected = 0
    private var games = listOf(FF7)

    private fun <T> store(
        name: String,
        serializer: kotlinx.serialization.KSerializer<T>,
        default: () -> T,
    ) = JsonFileStore(File(temp.root, name), serializer, default = default)

    private fun root(pkg: String) = File(temp.root, pkg).apply { mkdirs() }

    private fun file(
        pkg: String,
        game: String,
    ) = File(root(pkg), File(game).nameWithoutExtension + ".sav")

    private var clock = 1_000_000L

    /** The player saves in the emulator, at a later time than before. */
    private fun play(
        pkg: String,
        save: String,
        game: String = FF7,
    ) = file(pkg, game).run {
        writeText(save)
        clock += 10_000
        setLastModified(clock)
    }

    private fun saves(game: String = FF7) = layouts.keys.map { file(it, game).takeIf(File::exists)?.readText() }

    private val tools =
        object : ShareTools {
            override suspend fun <T> with(
                pkg: String,
                block: suspend (ShareSide) -> T,
            ): T {
                if (pkg in gone) throw HelperGone()
                sessions += pkg
                return block(side(pkg))
            }
        }

    private fun side(pkg: String) =
        ShareSide(
            pkg,
            PullRunner(
                NoSource,
                restorer(pkg),
                records,
                { settings },
                PullEnvironment(safety, { 5 }, File(temp.root, "tmp/$pkg")),
            ),
            collector,
            LocalRootAccess(),
            { pkg in open },
        ) { LaunchGlances(listOf(glance(pkg))) }

    private var layoutOfArms = "armsx1"

    private fun definitionOf(pkg: String) =
        definitions.single { it.id == pkg }.let { if (pkg == ARMS) it.copy(layout = layoutOfArms) else it }

    private fun glance(pkg: String): LaunchGlance {
        val root = root(pkg)
        val targets =
            games.map {
                val name = File(it).nameWithoutExtension
                GameTarget(LocalGame(it, 0, 0, "psx", GameIdentity("psx", name, name, name, 0), null), 1, it)
            }
        val entries =
            games.associateWith {
                val save = file(pkg, it)
                if (save.exists()) {
                    mapOf(save.name to FileEntry(save.name, false, save.length(), save.lastModified()))
                } else {
                    emptyMap()
                }
            }
        val run = EmulatorRun(pkg, definitionOf(pkg), root.path, emptyList(), emptyMap())
        return LaunchGlance(run, targets, BackupPlan(targets.filter { pkg in unsent }, emptyList(), entries))
    }

    private val collector =
        object : SaveCollector {
            override fun collect(
                request: CollectRequest,
                into: File,
            ): CollectResult {
                collected++
                val save = File(request.saveRoot, request.game.titleId + ".sav")
                val text = save.readText()
                if (text == "locked") return CollectResult.Refused(Refusal.Io("locked"))
                into.writeText(text)
                val hash = if (request.saveRoot in rewriting) "rewritten $text" else "hash of $text"
                return CollectResult.Collected(save.name, hash, SaveChange.CHANGED, byteArrayOf(1))
            }

            override fun cardIds(
                layout: String,
                saveRoot: String,
                cardPath: String,
            ) = emptyList<String>()

            override fun subdirs(layout: String) = emptyList<String>()
        }

    private fun restorer(pkg: String) =
        object : SaveRestorer {
            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                if (pkg in refusing) return RestoreResult.Refused(Refusal.Io("full"))
                val save = File(request.collect.saveRoot, request.collect.game.titleId + ".sav")
                request.note(save.path)
                unit.copyTo(save, overwrite = true)
                beforeWrite(pkg)
                return RestoreResult.Restored(byteArrayOf(2))
            }
        }

    private object NoSource : SaveSource {
        override suspend fun saves(
            romIds: List<Int>,
            slot: String,
            deviceId: String,
        ): List<RommSave> = error("not used")

        override suspend fun states(romIds: List<Int>): List<RommState> = error("not used")

        override suspend fun downloadSave(
            id: Int,
            deviceId: String,
            into: File,
        ) = error("not used")

        override suspend fun downloadState(
            id: Int,
            into: File,
        ) = error("not used")
    }

    private val exchange by lazy { SaveExchange(tools, File(temp.root, "units")) }
    private val sharer by lazy { SaveSharer(shared, { settings }, definitions, tools, exchange) }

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
            val unit = SharedUnit(file(DUCK, FF7), "FF7.sav", "h")
            assertIs<CopyOutcome.Failed>(side(ARMS).give(mapOf("/games/other.chd" to unit)).values.single())
            assertEquals(mapOf(ARMS to CopyOutcome.NoSave), exchange.copy("/games/other.chd", DUCK, listOf(ARMS)))
        }

    @Test
    fun aNewSaveReachesTheOtherEmulators() =
        runTest {
            play(DUCK, "one")
            assertEquals(SaveSharer.Ran(setOf(ARMS, RETRO)), sharer.run(DUCK))
            assertEquals(listOf("one", "one", "one"), saves())
            play(ARMS, "two")
            assertEquals(setOf(DUCK, RETRO), sharer.run(ARMS).changed)
            assertEquals(listOf("two", "two", "two"), saves())
            assertEquals(
                3,
                shared
                    .read()
                    .games
                    .getValue(FF7)
                    .members.values
                    .count { it.version == 2 },
            )
        }

    @Test
    fun aSaveWhoseFilesAreUnchangedIsNotCollected() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            collected = 0
            assertEquals(SaveSharer.Ran(), sharer.run())
            assertEquals(0, collected)
        }

    @Test
    fun aCopyThatStoppedGoesOnWithoutAQuestion() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            play(DUCK, "two")
            beforeWrite = { if (it == RETRO) error("the app ends") }
            runCatching { sharer.run() }
            beforeWrite = {}
            // The next sync would put the save that was cut off back.
            play(RETRO, "one").also { file(RETRO, FF7).setLastModified(1_010_000) }
            sharer.run()
            assertEquals(listOf("two", "two", "two"), saves())
            assertTrue(shared.read().questions.isEmpty())
        }

    @Test
    fun anOpenEmulatorGetsItLater() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            play(DUCK, "two")
            open += ARMS
            assertEquals(setOf(RETRO), sharer.run(DUCK).changed)
            open.clear()
            assertEquals(setOf(ARMS), sharer.run(ARMS).changed)
            assertEquals(listOf("two", "two", "two"), saves())
        }

    @Test
    fun anEmulatorThatWasPlayedMeanwhileIsAskedAbout() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            open += ARMS
            play(DUCK, "two")
            sharer.run(DUCK)
            play(ARMS, "mine")
            open.clear()
            assertEquals(SaveSharer.Ran(asks = setOf(FF7)), sharer.run(ARMS))
            assertEquals(listOf("two", "mine", "two"), saves())
            // Asked once.
            assertEquals(SaveSharer.Ran(), sharer.run())
            val choice =
                shared
                    .read()
                    .questions
                    .getValue(FF7)
                    .choices
                    .getValue(ARMS)
            assertEquals(ShareChoice("hash of mine", clock), choice)
            sharer.answer(FF7, ARMS, choice.hash)
            assertEquals(setOf(DUCK, RETRO), sharer.run().changed)
            assertEquals(listOf("mine", "mine", "mine"), saves())
            assertEquals(ShareRecords(shared.read().games), shared.read())
        }

    @Test
    fun anAnswerForASaveThatChangedSinceIsAskedAgain() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "two")
            sharer.run()
            sharer.answer(FF7, ARMS, "hash of two")
            play(ARMS, "three")
            sharer.run()
            assertEquals(listOf("one", "three", null), saves())
            assertEquals(
                "hash of three",
                shared
                    .read()
                    .questions
                    .getValue(FF7)
                    .choices
                    .getValue(ARMS)
                    .hash,
            )
            assertTrue(shared.read().answers.isEmpty())
        }

    @Test
    fun onlyTheGamesThePlayerWantsAreKeptTheSame() =
        runTest {
            games = listOf(FF7, CRASH)
            settings = settings.copy(sameSaves = SameSaves().with(CRASH, true))
            play(DUCK, "one")
            play(DUCK, "crash", CRASH)
            sharer.run()
            assertEquals(listOf("one", null, null), saves())
            assertEquals(listOf("crash", "crash", "crash"), saves(CRASH))
            settings = settings.copy(sameSaves = SameSaves(all = true).with(CRASH, false))
            play(DUCK, "more", CRASH)
            sharer.run()
            assertEquals(listOf("one", "one", "one"), saves())
            assertEquals(listOf("more", "crash", "crash"), saves(CRASH))
            assertEquals(setOf(FF7), shared.read().games.keys)
        }

    @Test
    fun withNothingToKeepTheSameNoEmulatorIsRead() =
        runTest {
            settings = settings.copy(sameSaves = SameSaves())
            play(DUCK, "one")
            assertEquals(SaveSharer.Ran(), sharer.run())
            settings = settings.copy(sameSaves = SameSaves(all = true), watched = setOf(DUCK))
            assertEquals(SaveSharer.Ran(), sharer.run())
            assertTrue(sessions.isEmpty())
        }

    @Test
    fun aSaveThatCannotBeReadStays() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "locked")
            assertEquals(setOf(RETRO), sharer.run().changed)
            assertEquals(listOf("one", "locked", "one"), saves())
        }

    @Test
    fun aCopyThatCannotBeReadBackIsTriedAgain() =
        runTest {
            play(DUCK, "one")
            beforeWrite = { gone += it }
            sharer.run()
            assertNull(
                shared
                    .read()
                    .games
                    .getValue(FF7)
                    .members[ARMS],
            )
            beforeWrite = {}
            gone.clear()
            assertEquals(SaveSharer.Ran(), sharer.run())
            assertEquals(
                3,
                shared
                    .read()
                    .games
                    .getValue(FF7)
                    .members.size,
            )
        }

    @Test
    fun thePreferredSaveGoesToTheOthers() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "two")
            assertTrue(sharer.prefer(FF7, DUCK))
            assertEquals(setOf(ARMS, RETRO), sharer.run().changed)
            assertEquals(listOf("one", "one", "one"), saves())
        }

    @Test
    fun aSaveOutOfReachIsNotPreferred() =
        runTest {
            assertFalse(sharer.prefer(FF7, DUCK))
            play(DUCK, "one")
            open += DUCK
            assertFalse(sharer.prefer(FF7, DUCK))
            assertTrue(shared.read().answers.isEmpty())
        }

    @Test
    fun aCopyWithAHashOfItsOwnIsStillTheSameSave() =
        runTest {
            rewriting += root(ARMS).path
            play(DUCK, "one")
            assertEquals(setOf(ARMS, RETRO), sharer.run().changed)
            assertEquals(SaveSharer.Ran(), sharer.run())
            play(DUCK, "two")
            assertEquals(setOf(ARMS, RETRO), sharer.run().changed)
            play(ARMS, "three")
            assertEquals(setOf(DUCK, RETRO), sharer.run().changed)
            assertEquals(listOf("three", "three", "three"), saves())
            assertTrue(shared.read().questions.isEmpty())
        }

    private fun sent(pkg: String) =
        records.update { all ->
            all.withGame(FF7, 1, pkg) {
                it.copy(
                    contentHash = "in RomM",
                    slot = "autosave",
                    syncedSaveAt = "2026-12-24",
                    syncedLayout = "duckstation",
                )
            }
        }

    private fun record(pkg: String) = checkNotNull(records.read().game(pkg, FF7))

    @Test
    fun aCopyOfASaveInRommIsNotSentAgain() =
        runTest {
            play(DUCK, "one")
            sent(DUCK)
            sharer.run()
            val copy = record(ARMS)
            assertEquals(
                listOf("in RomM", "autosave", "duckstation"),
                listOf(copy.contentHash, copy.slot, copy.syncedLayout),
            )
            assertFalse(copy.putBackHere)
            unsent += DUCK
            play(DUCK, "two")
            sharer.run()
            assertTrue(record(ARMS).putBackHere)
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
}
