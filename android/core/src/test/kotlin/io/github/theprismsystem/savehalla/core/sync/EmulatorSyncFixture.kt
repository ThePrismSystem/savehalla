package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupEnvironment
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SaveUploader
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.backup.UnreadableCard
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.OptionSource
import io.github.theprismsystem.savehalla.core.definitions.Setting
import io.github.theprismsystem.savehalla.core.definitions.SettingFormat
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentifier
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.match.CatalogSource
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RomPage
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommPlatform
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.romm.SaveUpload
import io.github.theprismsystem.savehalla.core.romm.StateUpload
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest

abstract class EmulatorSyncFixture {
    protected val dir: File = Files.createTempDirectory("sync").toFile()
    protected val games = File(dir, "games").apply { mkdirs() }
    protected val root = File(dir, "dolphin").apply { mkdirs() }
    protected val disc = File(games, "SaveHalla Disc (USA).iso").apply { writeText("disc") }
    protected val gci = "GC/USA/Card A/01-GSHE-SaveHalla.gci"
    protected val pkg = "org.dolphinemu.dolphinemu"
    protected val gshe = GameIdentity("gamecube", "47534845", "GSHE", "GSHE", 0)

    protected val dolphin =
        EmulatorDefinition(
            "dolphin",
            "Dolphin",
            listOf(pkg),
            "dolphin_standalone",
            listOf("gamecube"),
            mapOf("gamecube" to listOf("iso")),
            listOf(root.path),
            options =
                listOf(
                    OptionSource(
                        Setting("{root}/Config/Dolphin.ini", SettingFormat.INI, "SlotA", "Core"),
                        "SlotA",
                        "8",
                    ),
                ),
            states =
                listOf(
                    StateRule(
                        "StateSaves",
                        "^(?<id>[A-Z0-9]{4})[A-Z0-9]{2}\\.s(?<slot>\\d{2})$",
                        IdForm.ASCII_TITLE_ID,
                    ),
                ),
        )

    protected val withFolders =
        dolphin.copy(
            gameFolders =
                listOf(
                    Setting(
                        "{root}/Config/Dolphin.ini",
                        SettingFormat.INI,
                        section = "General",
                        keyPattern = "ISOPath\\d+",
                    ),
                ),
        )

    protected val settings =
        JsonFileStore(File(dir, "settings.json"), Settings.serializer()) {
            Settings(
                deviceName = "Thor",
                serverUrl = "https://romm.example",
                deviceId = "dev-1",
                backupStarted = true,
                gameFolders = listOf(games.path),
                watched = setOf(pkg),
            )
        }
    protected val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    protected val library =
        JsonFileStore(File(dir, "library.json"), LibraryIndex.serializer()) { LibraryIndex(emptyList()) }
    protected val stores =
        SyncStores(
            settings,
            records,
            library,
            JsonFileStore(File(dir, "answers.json"), MatchAnswers.serializer()) { MatchAnswers() },
            JsonFileStore(File(dir, "times.json"), RefreshTimes.serializer()) { RefreshTimes() },
        )

    protected var now = 10 * DAY
    protected val sleeps = mutableListOf<Long>()

    /** Runs whenever a sync waits, as an emulator that keeps writing would. */
    protected var onSleep: () -> Unit = {}
    protected val identities = mutableMapOf(disc.name to gshe)

    /** The names of the files whose ID was read, in order. */
    protected val opened = mutableListOf<String>()
    protected val identified get() = opened.size
    protected val identifier =
        object : GameIdentifier {
            override val version = "1"

            override fun identify(
                path: String,
                platform: String?,
            ): GameIdentity? {
                opened += File(path).name
                return identities[File(path).name]?.takeIf { it.platform == platform }
            }
        }

    protected fun rom(
        id: Int,
        titleId: String?,
        platform: String = "ngc",
        hashes: Set<String> = emptySet(),
    ) = CatalogRom(id, "Game $id", "game$id.iso", platform, titleId, emptyList(), null, hashes)

    protected var roms = mutableListOf(rom(7, "47534845"))
    protected var platformCalls = 0

    /** How often a sync asked for one of RomM's games by its ID. */
    protected var romCalls = 0
    protected var romFailure: RommException? = null
    protected var catalogFailure: RommException? = null
    protected var savedFailure: RommException? = null
    protected val source =
        object : CatalogSource {
            override suspend fun platforms(): List<RommPlatform> {
                platformCalls++
                catalogFailure?.let { throw it }
                return listOf(
                    RommPlatform(1, "ngc", "GameCube"),
                    RommPlatform(2, "psx", "PlayStation"),
                    RommPlatform(3, "gba", "Game Boy Advance"),
                    RommPlatform(4, "nds", "Nintendo DS"),
                    RommPlatform(5, "ps2", "PlayStation 2"),
                    RommPlatform(6, "wii", "Wii"),
                ) + MORE_PLATFORMS.mapIndexed { i, slug -> RommPlatform(i + 7, slug, slug) }
            }

            override suspend fun roms(
                platformId: Int,
                offset: Int,
                limit: Int,
            ): RomPage {
                val slug = (listOf("ngc", "psx", "gba", "nds", "ps2", "wii") + MORE_PLATFORMS)[platformId - 1]
                return RomPage(roms.filter { it.platformSlug == slug }.drop(offset).take(limit), null)
            }

            override suspend fun rom(id: Int): CatalogRom? {
                romCalls++
                romFailure?.let { throw it }
                return roms.find { it.id == id }
            }

            override suspend fun savedRoms(states: Boolean): Set<Int> {
                savedFailure?.let { throw it }
                val saves = remoteSaves.filter { it.slot == Settings.SHARED_SLOT }.map { it.romId }
                return (saves + remoteStates.map { it.romId }).toSet()
            }
        }

    protected val catalogStore =
        JsonFileStore(File(dir, "catalog.json"), CatalogCache.serializer()) { CatalogCache() }

    protected val requests = mutableListOf<CollectRequest>()
    protected val cards = mutableMapOf<String, List<String>>()

    /** Memory cards, by path below the save root, that have no save. */
    protected val blankCards = mutableSetOf<String>()

    /** Memory cards, by path below the save root, that can't be read. */
    protected val unreadableCards = mutableSetOf<String>()

    /** Memory cards, by path below the save root, that are damaged. */
    protected val damagedCards = mutableSetOf<String>()

    /** The game every card holds, when set. */
    protected var cardOwner: String? = null
    protected var answer: CollectResult? = null

    /** Runs as a save is collected. */
    protected var whileCollecting: () -> Unit = {}

    protected val collector =
        object : SaveCollector {
            override fun collect(
                request: CollectRequest,
                into: File,
            ): CollectResult {
                requests += request
                into.writeText("unit")
                whileCollecting()
                return answer
                    ?: CollectResult.Collected("save.gci", "content", SaveChange.CHANGED, byteArrayOf(1))
            }

            override fun cardIds(
                layout: String,
                saveRoot: String,
                cardPath: String,
            ): List<String> {
                val path = cardPath.removePrefix("$saveRoot/")
                if (path in unreadableCards) throw IOException("Couldn't read the memory card $path (IO)")
                if (path in damagedCards) throw UnreadableCard("DAMAGED")
                return cardOwner?.let(::listOf) ?: cards[path].orEmpty()
            }

            override fun isBlankCard(
                layout: String,
                saveRoot: String,
                cardPath: String,
            ) = cardPath.removePrefix("$saveRoot/") in blankCards

            override fun subdirs(layout: String) =
                when (layout) {
                    "duckstation", "pcsx2_standalone" -> listOf("memcards")
                    "eden", "citron", "lemon" ->
                        listOf("nand/user/save/0000000000000000", "nand/system/save/8000000000000010/su/avators")
                    "azahar", "citra" -> listOf("sdmc/Nintendo 3DS")
                    "ppsspp_standalone" -> listOf("PSP/SAVEDATA")
                    "vita3k" -> listOf("ux0/user")
                    "aps3e", "armsx3", "rpcs3" -> listOf("dev_hdd0/home")
                    "cemu" -> listOf("mlc01/usr/save")
                    "armsx1" -> listOf("psxlab/cards")
                    "xendroid", "xenia_edge" -> listOf("content")
                    "peanuts" -> listOf("saves")
                    "flycast_standalone" -> emptyList()
                    else -> DefinitionLoader.packed[layout]?.folders ?: listOf("GC", "Wii")
                }
        }

    protected val saves = mutableListOf<SaveUpload>()

    /** When RomM says that it got an upload. */
    protected var storedAt: (SaveUpload) -> String = { "now" }
    protected var uploadFailure: RommException? = null
    protected val states = mutableListOf<StateUpload>()
    protected val uploader =
        object : SaveUploader {
            override suspend fun uploadSave(upload: SaveUpload): RommSave {
                uploadFailure?.let { throw it }
                saves += upload
                return RommSave(
                    1,
                    upload.fileName,
                    upload.slot,
                    storedAt(upload),
                    upload.contentHash,
                    upload.romId,
                    upload.emulator,
                    null,
                )
            }

            override suspend fun uploadState(upload: StateUpload): RommState {
                states += upload
                // RomM always lists a state's hash: its MD5 for a file that isn't a zip.
                val hash = FileHasher.hash(upload.body).md5
                return RommState(1, upload.fileName, "now", upload.romId, hash, upload.emulator, null)
            }
        }

    protected var helperGone = false

    /** Whether the emulator is open. */
    protected var running = false

    /** How often a sync asked, right before a write, whether the emulator runs. */
    protected var asked = 0

    /** Walks list everything but say they stopped short, as past the helper's entry limit. */
    protected var truncateWalks = false

    /** Folders, by path, whose own listing stops short. */
    protected val cutFolders = mutableSetOf<String>()

    /** File names the helper can't read, as when one goes away between the walk and its hash. */
    protected val unreadable = mutableSetOf<String>()
    protected open val access: SaveRootAccess =
        object : SaveRootAccess {
            override suspend fun exists(path: String) = File(path).exists()

            override suspend fun readText(path: String): String? {
                if (File(path).name in unreadable) throw IOException("IO")
                return File(path).takeIf { it.isFile }?.readText()
            }

            override suspend fun walk(
                root: String,
                maxDepth: Int,
            ): Walked? {
                if (helperGone) throw HelperGone()
                val start = File(root)
                if (!start.isDirectory) return null
                val entries =
                    start
                        .walkTopDown()
                        .maxDepth(maxDepth)
                        .filter { it != start }
                        .map {
                            FileEntry(
                                it.relativeTo(start).invariantSeparatorsPath,
                                it.isDirectory,
                                if (it.isFile) it.length() else 0,
                                it.lastModified(),
                            )
                        }.toList()
                return Walked(entries, truncateWalks || root in cutFolders)
            }

            override suspend fun copy(
                path: String,
                into: File,
            ) {
                if (!File(path).isFile) throw IOException("missing $path")
                File(path).copyTo(into, overwrite = true)
            }

            override suspend fun sha256(path: String): String =
                if (File(path).name in unreadable) {
                    throw IOException("IO")
                } else {
                    MessageDigest
                        .getInstance(
                            "SHA-256",
                        ).digest(File(path).readBytes())
                        .joinToString("") { "%02x".format(it) }
                }

            override suspend fun write(
                path: String,
                from: File,
            ) {
                from.copyTo(File(path), overwrite = true)
            }

            override suspend fun remove(path: String) {
                File(path).delete()
            }
        }

    protected var remoteSaves = listOf<RommSave>()
    protected var remoteStates = listOf<RommState>()
    protected var listings = 0
    protected var listFailure: RommException? = null
    protected val restored = mutableListOf<RestoreRequest>()

    /** Why sigil won't restore, if it won't. */
    protected var refusal: Refusal? = null
    protected val saveSource =
        object : SaveSource {
            override suspend fun saves(
                romIds: List<Int>,
                slot: String,
                deviceId: String,
            ): List<RommSave> {
                listings++
                listFailure?.let { throw it }
                return remoteSaves.filter { it.romId in romIds && it.slot == slot }
            }

            override suspend fun states(romIds: List<Int>) = remoteStates.filter { it.romId in romIds }

            override suspend fun downloadSave(
                id: Int,
                deviceId: String,
                into: File,
            ) = into.writeText("unit $id")

            override suspend fun downloadState(
                id: Int,
                into: File,
            ) = into.writeText("state $id")
        }

    /** Where a test keeps the file that is at [path] on the device. */
    protected open fun at(path: String): String = path

    protected val restorer =
        object : SaveRestorer {
            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                restored += request
                refusal?.let { return RestoreResult.Refused(it) }
                val collect = request.collect
                val stem = File(collect.contentPath).nameWithoutExtension
                val path =
                    when (collect.layout) {
                        "melonds", "mgba_standalone" -> "$stem.sav"
                        "desmume" -> "$stem.dsv"
                        "mupen64plus_standalone" -> checkNotNull(collect.n64).forSigil("$stem.eep")
                        "libretro", "mgba" -> "$stem.srm"
                        "azahar" -> "$CONSOLE/title/${collect.game.saveId}/data/00000001/main"
                        else -> gci
                    }
                val file = File(Redirects(collect.redirects).real(collect.saveRoot, path))
                request.note(file.path)
                val written = File(at(collect.n64?.onDevice(file.path) ?: file.path))
                written.apply { parentFile.mkdirs() }.writeText("restored")
                return RestoreResult.Restored(byteArrayOf(3))
            }
        }

    protected fun twoWay() =
        TwoWay(
            saveSource,
            PullRunner(
                saveSource,
                restorer,
                records,
                settings::read,
                PullEnvironment(
                    safetyIn(File(dir, "safety")) { now },
                    { now },
                    File(dir, "tmp"),
                    collector = collector,
                ),
            ),
        ) {
            asked++
            running
        }

    protected fun glanceSync(definitions: List<EmulatorDefinition> = listOf(dolphin)) =
        EmulatorSync(
            stores,
            definitions,
            LibraryScanner(definitions, identifier),
            CatalogSync(source, catalogStore),
            collector,
            SyncClock({ now }, { sleeps += it }),
        )

    /** What the syncs said they were doing. */
    protected val steps = mutableListOf<SyncStep>()

    /** Runs when a sync looks at the clock, which it does before it scans the game folders. */
    protected var onClock: () -> Unit = {}

    /** Whether a run stops when it finds saves in folders that weren't known. */
    protected var newFoldersStop = false

    protected fun sync(
        definitions: List<EmulatorDefinition> = listOf(dolphin),
        hashLimit: Long = LibraryScanner.DEFAULT_HASH_LIMIT,
        forPackage: String = pkg,
        twoWay: TwoWay? = null,
        unlessRunning: (suspend (String) -> Boolean)? = null,
    ) = runBlocking {
        val runner =
            BackupRunner(
                collector,
                uploader,
                records,
                settings::read,
                BackupEnvironment(File(dir, "tmp"), { "5.0" }, { now }, step = { steps += it }) { path, into ->
                    access.copy(path, into)
                },
            )
        val catalog =
            CatalogSync(source, catalogStore)
        EmulatorSync(
            stores,
            definitions,
            LibraryScanner(definitions, identifier, hashLimit),
            catalog,
            collector,
            SyncClock({ now.also { onClock() } }, {
                sleeps += it
                onSleep()
            }),
        ).sync(forPackage, access, runner, twoWay, StopWhen(unlessRunning, newFoldersStop))
    }

    protected fun write(
        path: String,
        text: String = "save",
        under: File = root,
    ) = File(under, path).apply { parentFile.mkdirs() }.writeText(text)

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    companion object {
        const val DAY = 24L * 60 * 60 * 1000

        /** Where Azahar's layout has the saves and the extra data of all games. */
        val CONSOLE = "0".repeat(32).let { "sdmc/Nintendo 3DS/$it/$it" }
        val MORE_PLATFORMS =
            listOf(
                "switch",
                "3ds",
                "psp",
                "psvita",
                "ps3",
                "wiiu",
                "xbox",
                "xbox360",
                "n64",
                "dc",
                "segacd",
                "saturn",
            ) +
                listOf("pico", "scummvm")
    }
}

/** RomM's hash of the state the fake sources send for [id]: the MD5 of its bytes. */
internal fun fakeStateHash(id: Int): String =
    java.security.MessageDigest
        .getInstance("MD5")
        .digest("state $id".toByteArray())
        .joinToString("") { "%02x".format(it) }
