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
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.PullEnvironment
import io.github.theprismsystem.savehalla.core.sync.PullRunner
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import io.github.theprismsystem.savehalla.core.sync.safetyIn
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

internal const val FF7 = "/games/FF7.chd"
internal const val CRASH = "/games/Crash.chd"
internal const val DUCK = "org.duck"
internal const val ARMS = "org.arms"
internal const val RETRO = "org.retro"

/** Three PlayStation emulators, each with its saves as `<game>.sav` in a folder of its own. */
abstract class ShareFixture {
    @get:Rule
    val temp = TemporaryFolder()

    protected val layouts = mapOf(DUCK to "duckstation", ARMS to "armsx1", RETRO to "swanstation")
    protected val definitions =
        layouts.map { (pkg, layout) ->
            EmulatorDefinition(pkg, pkg, listOf(pkg), layout, listOf("psx"), emptyMap(), emptyList())
        }
    protected var settings =
        Settings(
            serverUrl = "https://romm.example",
            deviceId = "dev-1",
            backupStarted = true,
            watched = layouts.keys,
            sameSaves = SameSaves(all = true),
        )
    protected val records by lazy { store("records.json", SyncRecords.serializer()) { SyncRecords() } }
    protected val shared by lazy { store("share.json", ShareRecords.serializer()) { ShareRecords() } }
    protected val safety by lazy { safetyIn(File(temp.root, "safety")) { 5 } }
    protected val open = mutableSetOf<String>()
    protected val gone = mutableSetOf<String>()

    /** Why each of these can't be reached, or why its saves can't be read. */
    protected val failing = mutableMapOf<String, String>()
    protected val problems = mutableMapOf<String, String>()

    /** How many more times each of these is seen closed before it opens. */
    protected val looks = mutableMapOf<String, Int>()

    /** Told of each restore before it writes, by package. */
    protected var beforeWrite: (String) -> Unit = {}
    protected val refusing = mutableSetOf<String>()

    /** The emulators for which the game gives no ID. */
    protected val withoutId = mutableSetOf<String>()

    /** The profile each emulator plays as. */
    protected val profiles = mutableMapOf<String, String>()

    /** Those whose saves changed since they were listed. */
    protected val stale = mutableSetOf<String>()

    /** The emulators whose saves are still to go to RomM. */
    protected val unsent = mutableSetOf<String>()

    /** The emulators that keep the saves of all games on one card, and what the last look found for one of them. */
    protected val onCard = mutableSetOf<String>()
    protected var afterLook: (String) -> Unit = {}

    /** The save folders whose format gives a save a hash of its own. */
    protected val rewriting = mutableSetOf<String>()
    protected val sessions = mutableListOf<String>()
    protected var collected = 0
    protected var games = listOf(FF7)

    protected fun <T> store(
        name: String,
        serializer: kotlinx.serialization.KSerializer<T>,
        default: () -> T,
    ) = JsonFileStore(File(temp.root, name), serializer, default = default)

    protected fun root(pkg: String) = File(temp.root, pkg).apply { mkdirs() }

    protected fun file(
        pkg: String,
        game: String,
    ) = File(root(pkg), if (pkg in onCard) CARD else File(game).nameWithoutExtension + ".sav")

    protected var clock = 1_000_000L

    /** The player saves in the emulator, at a later time than before. */
    protected fun play(
        pkg: String,
        save: String,
        game: String = FF7,
    ) = file(pkg, game).run {
        writeText(save)
        clock += 10_000
        setLastModified(clock)
    }

    /** What the card of [pkg] has, by game. */
    protected fun cardOf(pkg: String): Map<String, String> =
        File(root(pkg), CARD).takeIf(File::exists)?.readLines().orEmpty().associate {
            it.substringBefore('=') to it.substringAfter('=')
        }

    protected fun saves(game: String = FF7) = layouts.keys.map { file(it, game).takeIf(File::exists)?.readText() }

    protected val tools =
        object : ShareTools {
            override suspend fun <T> with(
                pkg: String,
                block: suspend (ShareSide) -> T,
            ): T {
                if (pkg in gone) throw HelperGone()
                failing[pkg]?.let { throw if (it == SIGNED_OUT) OutOfReach(it) else IOException(it) }
                sessions += pkg
                return block(side(pkg)).also { afterLook(pkg) }
            }
        }

    private fun opensNow(pkg: String): Boolean {
        val left = looks[pkg] ?: return false
        looks[pkg] = left - 1
        return left <= 0
    }

    protected fun side(pkg: String) =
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
            { toWrite ->
                if (toWrite) asksToWrite += pkg
                pkg in open || opensNow(pkg)
            },
        ) { problems[pkg]?.let { LaunchGlances(emptyList(), it) } ?: LaunchGlances(listOf(glance(pkg))) }

    /** The emulators asked about right before a write. */
    protected val asksToWrite = mutableSetOf<String>()

    protected var layoutOfArms = "armsx1"

    protected fun definitionOf(pkg: String) =
        definitions.single { it.id == pkg }.let { if (pkg == ARMS) it.copy(layout = layoutOfArms) else it }

    /** The games that another emulator's stopped restore left half written, by package. */
    protected val halfRestored = mutableMapOf<String, Set<String>>()

    private fun left(
        pkg: String,
        game: String,
    ) = GameKey(pkg, game) !in records.read().pendingPutBacks && game !in halfRestored[pkg].orEmpty()

    protected fun glance(pkg: String): LaunchGlance {
        val root = root(pkg)
        val targets =
            games.filter { left(pkg, it) }.map {
                val name = File(it).nameWithoutExtension
                val identity = GameIdentity("psx", name, name, name, 0).takeIf { pkg !in withoutId }
                GameTarget(LocalGame(it, 0, 0, "psx", identity, null), 1, it)
            }
        val entries =
            targets.map { it.game.path }.associateWith {
                val save = file(pkg, it)
                if (save.exists()) {
                    mapOf(
                        save.name to
                            FileEntry(
                                save.name,
                                false,
                                save.length(),
                                save.lastModified() - if (pkg in stale) 5000 else 0,
                            ),
                    )
                } else {
                    emptyMap()
                }
            }
        val run =
            EmulatorRun(
                pkg,
                definitionOf(pkg),
                root.path,
                root.list().orEmpty().sorted(),
                emptyMap(),
                profile = profiles[pkg],
            )
        return LaunchGlance(
            run,
            targets,
            BackupPlan(
                targets.filter {
                    pkg in unsent ||
                        records.read().game(pkg, FF7)?.putBackHere == true
                },
                emptyList(),
                entries,
            ),
            halfRestored[pkg].orEmpty(),
        )
    }

    protected val collector =
        object : SaveCollector {
            override fun collect(
                request: CollectRequest,
                into: File,
            ): CollectResult {
                collected++
                val card = File(request.saveRoot, CARD)
                val save = if (card.exists()) card else File(request.saveRoot, request.game.titleId + ".sav")
                val text = if (card.exists()) cardOf(card.parentFile.name)[request.game.titleId] else save.readText()
                if (text == null || text == "locked") {
                    return if (text == null) CollectResult.NoSaves() else CollectResult.Refused(Refusal.Io(text))
                }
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

    protected fun restorer(pkg: String) =
        object : SaveRestorer {
            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                if (pkg in refusing) return RestoreResult.Refused(Refusal.Io("full"))
                val id = request.collect.game.titleId
                val save = File(request.collect.saveRoot, if (pkg in onCard) CARD else "$id.sav")
                request.note(save.path)
                if (pkg in onCard) {
                    // As sigil, which starts a blank card when it isn't told of one.
                    val before = if (CARD in request.collect.listing) cardOf(pkg) else emptyMap()
                    val now = before + (id to unit.readText())
                    save.writeText(now.entries.joinToString("\n") { "${it.key}=${it.value}" })
                    clock += 10_000
                    save.setLastModified(clock)
                } else {
                    unit.copyTo(save, overwrite = true)
                }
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

    protected val exchange by lazy { SaveExchange(tools, File(temp.root, "units")) }
    protected val sharer by lazy { SaveSharer(shared, records, { settings }, { definitions }, tools, exchange) }

    protected fun sent(pkg: String) =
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

    protected fun record(pkg: String) = checkNotNull(records.read().game(pkg, FF7))

    protected companion object {
        const val CARD = "card.mcd"

        /** In [failing], that nothing can be reached. */
        const val SIGNED_OUT = "signed out"
    }
}
