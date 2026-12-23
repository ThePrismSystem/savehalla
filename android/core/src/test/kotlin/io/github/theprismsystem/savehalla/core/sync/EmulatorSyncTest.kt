package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupEnvironment
import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SaveUploader
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GameFolderSource
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.OptionSource
import io.github.theprismsystem.savehalla.core.definitions.PerGameFolders
import io.github.theprismsystem.savehalla.core.definitions.SaveFolders
import io.github.theprismsystem.savehalla.core.definitions.SaveRootSource
import io.github.theprismsystem.savehalla.core.definitions.SourceFormat
import io.github.theprismsystem.savehalla.core.definitions.StateRule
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
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class EmulatorSyncTest {
    private val dir: File = Files.createTempDirectory("sync").toFile()
    private val games = File(dir, "games").apply { mkdirs() }
    private val root = File(dir, "dolphin").apply { mkdirs() }
    private val disc = File(games, "SaveHalla Disc (USA).iso").apply { writeText("disc") }
    private val gci = "GC/USA/Card A/01-GSHE-SaveHalla.gci"
    private val pkg = "org.dolphinemu.dolphinemu"
    private val gshe = GameIdentity("gamecube", "47534845", "GSHE", "GSHE", 0)

    private val dolphin =
        EmulatorDefinition(
            "dolphin",
            "Dolphin",
            listOf(pkg),
            "dolphin_standalone",
            listOf("gamecube"),
            mapOf("gamecube" to listOf("iso")),
            listOf(root.path),
            options = listOf(OptionSource("Config/Dolphin.ini", "Core", "SlotA", "SlotA", "8")),
            states =
                listOf(
                    StateRule(
                        "StateSaves",
                        "^(?<id>[A-Z0-9]{4})[A-Z0-9]{2}\\.s(?<slot>\\d{2})$",
                        IdForm.ASCII_TITLE_ID,
                    ),
                ),
        )

    private val withFolders =
        dolphin.copy(
            gameFolders =
                listOf(
                    GameFolderSource("{root}/Config/Dolphin.ini", SourceFormat.INI, "General", "ISOPath\\d+"),
                ),
        )

    private val settings =
        JsonFileStore(File(dir, "settings.json"), Settings.serializer()) {
            Settings(
                deviceName = "Thor",
                deviceId = "dev-1",
                backupStarted = true,
                gameFolders = listOf(games.path),
                watched = setOf(pkg),
            )
        }
    private val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    private val library =
        JsonFileStore(File(dir, "library.json"), LibraryIndex.serializer()) { LibraryIndex(emptyList()) }
    private val stores =
        SyncStores(
            settings,
            records,
            library,
            JsonFileStore(File(dir, "answers.json"), MatchAnswers.serializer()) { MatchAnswers() },
            JsonFileStore(File(dir, "times.json"), RefreshTimes.serializer()) { RefreshTimes() },
        )

    private var now = 10 * DAY
    private val sleeps = mutableListOf<Long>()
    private val identities = mutableMapOf(disc.name to gshe)
    private var identified = 0
    private val identifier =
        object : GameIdentifier {
            override fun identify(
                path: String,
                platform: String?,
            ): GameIdentity? {
                identified++
                return identities[File(path).name]?.takeIf { it.platform == platform }
            }
        }

    private fun rom(
        id: Int,
        titleId: String?,
        platform: String = "ngc",
        hashes: Set<String> = emptySet(),
    ) = CatalogRom(id, "Game $id", "game$id.iso", platform, titleId, emptyList(), null, hashes)

    private var roms = mutableListOf(rom(7, "47534845"))
    private var platformCalls = 0
    private var catalogFailure: RommException? = null
    private val source =
        object : CatalogSource {
            override suspend fun platforms(): List<RommPlatform> {
                platformCalls++
                catalogFailure?.let { throw it }
                return listOf(
                    RommPlatform(1, "ngc", "GameCube"),
                    RommPlatform(2, "psx", "PlayStation"),
                    RommPlatform(3, "gba", "Game Boy Advance"),
                )
            }

            override suspend fun roms(
                platformId: Int,
                offset: Int,
                limit: Int,
            ): RomPage {
                val slug = mapOf(1 to "ngc", 2 to "psx", 3 to "gba").getValue(platformId)
                return RomPage(roms.filter { it.platformSlug == slug }.drop(offset).take(limit), null)
            }
        }

    private val requests = mutableListOf<CollectRequest>()
    private val cards = mutableMapOf<String, List<String>>()
    private var answer: CollectResult? = null

    private val collector =
        object : SaveCollector {
            override fun collect(
                request: CollectRequest,
                into: File,
            ): CollectResult {
                requests += request
                into.writeText("unit")
                return answer ?: CollectResult.Collected("save.gci", "content", "identity", true, byteArrayOf(1), 4)
            }

            override fun cardIds(
                layout: String,
                saveRoot: String,
                cardPath: String,
            ) = cards[cardPath.removePrefix("$saveRoot/")].orEmpty()

            override fun profiles(
                layout: String,
                saveRoot: String,
            ) = emptyList<String>()

            override fun subdirs(layout: String) =
                when (layout) {
                    "duckstation" -> listOf("memcards")
                    "peanuts" -> listOf("saves")
                    else -> listOf("GC", "Wii")
                }
        }

    private val saves = mutableListOf<SaveUpload>()
    private val states = mutableListOf<StateUpload>()
    private val uploader =
        object : SaveUploader {
            override suspend fun uploadSave(upload: SaveUpload): RommSave {
                saves += upload
                return RommSave(
                    1,
                    upload.fileName,
                    upload.slot,
                    "now",
                    upload.contentHash,
                    upload.romId,
                    upload.emulator,
                    null,
                )
            }

            override suspend fun uploadState(upload: StateUpload): RommState {
                states += upload
                return RommState(1, upload.fileName, "now", upload.romId, null, upload.emulator, null)
            }
        }

    private var helperGone = false
    private val access =
        object : SaveRootAccess {
            override suspend fun exists(path: String) = File(path).exists()

            override suspend fun readText(path: String) = File(path).takeIf { it.isFile }?.readText()

            override suspend fun walk(
                root: String,
                maxDepth: Int,
            ): List<FileEntry>? {
                if (helperGone) throw HelperGone()
                val start = File(root)
                if (!start.isDirectory) return null
                return start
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
            }

            override suspend fun copy(
                path: String,
                into: File,
            ) {
                if (!File(path).isFile) throw IOException("missing $path")
                File(path).copyTo(into, overwrite = true)
            }

            override suspend fun sha256(path: String): String =
                MessageDigest
                    .getInstance(
                        "SHA-256",
                    ).digest(File(path).readBytes())
                    .joinToString("") { "%02x".format(it) }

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

    private var remoteSaves = listOf<RommSave>()
    private var listings = 0
    private val restored = mutableListOf<RestoreRequest>()
    private val saveSource =
        object : SaveSource {
            override suspend fun saves(
                romIds: List<Int>,
                slot: String,
            ): List<RommSave> {
                listings++
                return remoteSaves
            }

            override suspend fun states(romIds: List<Int>) = emptyList<RommState>()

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
    private val restorer =
        object : SaveRestorer {
            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                restored += request
                write(gci, "restored")
                return RestoreResult.Restored("pulled", byteArrayOf(3))
            }
        }

    private fun twoWay() =
        TwoWay(
            saveSource,
            PullRunner(
                saveSource,
                restorer,
                records,
                settings::read,
                PullEnvironment(SafetyCopies(File(dir, "safety"), { now }), { now }, File(dir, "tmp")),
            ),
        ) { emptySet() }

    private fun glanceSync() =
        EmulatorSync(
            stores,
            listOf(dolphin),
            LibraryScanner(listOf(dolphin), identifier),
            CatalogSync(source, JsonFileStore(File(dir, "catalog.json"), CatalogCache.serializer()) { CatalogCache() }),
            collector,
            SyncClock({ now }, { sleeps += it }),
        )

    private fun sync(
        definitions: List<EmulatorDefinition> = listOf(dolphin),
        hashLimit: Long = LibraryScanner.DEFAULT_HASH_LIMIT,
        forPackage: String = pkg,
        twoWay: TwoWay? = null,
    ) = runBlocking {
        val runner =
            BackupRunner(
                collector,
                uploader,
                records,
                settings::read,
                BackupEnvironment(File(dir, "tmp"), { "5.0" }, { now }) { path, into -> access.copy(path, into) },
            )
        val catalog =
            CatalogSync(source, JsonFileStore(File(dir, "catalog.json"), CatalogCache.serializer()) { CatalogCache() })
        EmulatorSync(
            stores,
            definitions,
            LibraryScanner(definitions, identifier, hashLimit),
            catalog,
            collector,
            SyncClock({ now }, {
                sleeps +=
                    it
            }),
        ).sync(forPackage, access, runner, twoWay)
    }

    private fun write(
        path: String,
        text: String = "save",
        under: File = root,
    ) = File(under, path).apply { parentFile.mkdirs() }.writeText(text)

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun twoWayPullsANewerSaveForAClosedEmulator() {
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write(gci)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync(twoWay = twoWay()))
        assertEquals("autosave", saves.single().slot)
        remoteSaves =
            listOf(
                RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 7, "dolphin_standalone", "dev-2"),
            )
        assertEquals(SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList(), pulled = 1), sync(twoWay = twoWay()))
        assertEquals("restored", File(root, gci).readText())
        assertEquals(root.path, restored.single().collect.saveRoot)
    }

    @Test
    fun gameFoldersTheEmulatorNamesAreScanned() {
        val more = File(dir, "more").apply { mkdirs() }
        disc.renameTo(File(more, disc.name))
        settings.update { it.copy(gameFolders = emptyList()) }
        write("Config/Dolphin.ini", "[General]\nISOPaths = 1\nISOPath0 = ${more.path}\n")
        write(gci)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync(listOf(withFolders)))
        assertEquals(mapOf(pkg to listOf(more.path)), settings.read().emulatorFolders)
    }

    @Test
    fun aNewEmulatorFolderIsScannedTheSameDay() {
        settings.update { it.copy(gameFolders = emptyList()) }
        write(gci)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList()), sync(listOf(withFolders)))
        write("Config/Dolphin.ini", "[General]\nISOPath0 = ${games.path}\n")
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync(listOf(withFolders)))
    }

    @Test
    fun gamesInstalledInTheEmulatorAreFoundThroughTheHelper() {
        val installed = dolphin.copy(installedGames = listOf("Games"), folderGames = listOf("sys/marker.txt"))
        settings.update { it.copy(gameFolders = emptyList()) }
        identities["marker.txt"] = gshe
        write("Games/GSHE/sys/marker.txt", "marker")
        write(gci)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync(listOf(installed)))
        assertEquals("$root/Games/GSHE", requests.single().contentPath)
        assertEquals(
            pkg,
            library
                .read()
                .games
                .single()
                .installedBy,
        )
    }

    @Test
    fun anUninstalledGameLeavesTheLibrary() {
        val installed = dolphin.copy(installedGames = listOf("Games"), folderGames = listOf("sys/marker.txt"))
        settings.update { it.copy(gameFolders = emptyList()) }
        identities["marker.txt"] = gshe
        write("Games/GSHE/sys/marker.txt", "marker")
        sync(listOf(installed))
        File(root, "Games/GSHE").deleteRecursively()
        sync(listOf(installed))
        assertEquals(emptyList(), library.read().games)
    }

    @Test
    fun theEmulatorsOwnProfileIsUsedUntilThePlayerPicksOne() {
        val withProfile =
            dolphin.copy(
                profileFrom = SaveRootSource("{root}/config.yml", SourceFormat.YAML_KEY, "user-id"),
            )
        write("config.yml", "user-id: 01\n")
        write(gci)
        sync(listOf(withProfile))
        assertEquals("01", requests.single().profile)
        settings.update { it.copy(profiles = mapOf(pkg to "02")) }
        write(gci, "changed")
        sync(listOf(withProfile))
        assertEquals("02", requests.last().profile)
    }

    private val raPkg = "com.retroarch.aarch64"
    private val ra = File(dir, "retroarch").apply { mkdirs() }
    private val raData = File(dir, "retroarch-data")
    private val quest = GameIdentity("gba", "AGBQUEST", "AGBQUEST", "AGBQUEST", 0)
    private val retroarch =
        EmulatorDefinition(
            "retroarch",
            "RetroArch",
            listOf(raPkg),
            "libretro",
            listOf("gba"),
            mapOf("gba" to listOf("gba")),
            listOf(ra.path),
            states = listOf(StateRule("", "^(?<id>.+)\\.state(?<slot>\\d*)$", IdForm.CONTENT_STEM)),
            perCore = true,
        )
    private val raConfig = "content_history_dir = \"${raData.path}\"\nlibretro_info_path = \"${raData.path}/info\"\n"
    private val webdav = "cloud_sync_enable = \"true\"\ncloud_sync_driver = \"webdav\"\n"

    private fun retroArchGame(
        history: Boolean = true,
        config: String = raConfig,
    ): File {
        settings.update { it.copy(watched = setOf(raPkg), serverUrl = "https://romm.example") }
        val game = File(games, "Quest (USA).gba").apply { writeText("rom") }
        identities[game.name] = quest
        roms += rom(9, "AGBQUEST", platform = "gba")
        write("retroarch.cfg", config, ra)
        File(raData, "info/mgba_libretro.info").apply { parentFile.mkdirs() }.writeText("corename = \"mGBA\"\n")
        if (history) {
            File(raData, "content_history.lpl")
                .writeText(
                    "{\"items\":[{\"path\":\"${game.path}\",\"core_path\":\"/cores/mgba_libretro_android.so\"}]}",
                )
        }
        return game
    }

    private fun raSync() = sync(listOf(dolphin, retroarch), forPackage = raPkg)

    @Test
    fun retroArchSyncingWithThisRommIsSkipped() {
        retroArchGame(config = raConfig + webdav + "webdav_url = \"https://romm.example/api/sync/retroarch/\"\n")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        assertEquals(SyncResult.Skipped(SkipReason.SYNCS_ITSELF), raSync())
        assertEquals(setOf(raPkg), records.read().ownSync)
        assertEquals(emptyList(), saves)
    }

    @Test
    fun syncToAnotherServerIsIgnored() {
        retroArchGame(config = raConfig + webdav + "webdav_url = \"https://other.example/api/sync/retroarch/\"\n")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), raSync())
        assertEquals(emptySet(), records.read().ownSync)
    }

    @Test
    fun gameUsesItsCoresLayout() {
        retroArchGame()
        write("saves/mGBA/Quest (USA).srm", under = ra)
        write("saves/mGBA/Quest (USA) II.srm", under = ra)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), raSync())
        val request = requests.single()
        assertEquals("mgba", request.layout)
        assertEquals("${ra.path}/saves/mGBA", request.saveRoot)
        assertEquals(setOf("Quest (USA).srm", "Quest (USA) II.srm"), request.listing.toSet())
        assertEquals("mgba", saves.single().emulator)
    }

    @Test
    fun gameWithoutACoreIsNoted() {
        val game = retroArchGame(history = false)
        write("saves/mGBA/Quest (USA).srm", under = ra)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList()), raSync())
        assertEquals(setOf(game.path), records.read().noCore)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun retroArchWithoutItsConfigWaitsForACore() {
        val game = retroArchGame()
        File(ra, "retroarch.cfg").delete()
        write("saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(setOf(game.path), records.read().noCore)
    }

    @Test
    fun coreWithoutAnInfoFileWaits() {
        val game = retroArchGame()
        File(raData, "info/mgba_libretro.info").delete()
        write("saves/mGBA/Quest (USA).srm", under = ra)
        raSync()
        assertEquals(setOf(game.path), records.read().noCore)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun playlistsNameCoresTheHistoryDoesnt() {
        val playlists = File(raData, "playlists")
        val game = retroArchGame(history = false, config = raConfig + "playlist_directory = \"${playlists.path}\"\n")
        File(playlists, "builds").mkdirs()
        File(playlists, "notes.txt").writeText("not a playlist")
        File(playlists, "Nintendo - Game Boy Advance.lpl")
            .writeText("{\"items\":[{\"path\":\"${game.path}\",\"core_path\":\"/cores/mgba_libretro_android.so\"}]}")
        write("saves/mGBA/Quest (USA).srm", under = ra)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), raSync())
        assertEquals("mgba", requests.single().layout)
    }

    @Test
    fun savesBesideStatesInOneFolderAreBackedUp() {
        val both = File(ra, "both")
        retroArchGame(
            config = raConfig + "savefile_directory = \"${both.path}\"\nsavestate_directory = \"${both.path}\"\n",
        )
        write("both/mGBA/Quest (USA).srm", under = ra)
        write("both/mGBA/Quest (USA).state1", under = ra)
        // The save and the state.
        assertEquals(SyncResult.Ran(BackupOutcome.Done(2, 0), emptyList()), raSync())
        assertEquals("${both.path}/mGBA", requests.single().saveRoot)
        assertEquals("mgba", saves.single().emulator)
        assertEquals("mgba", states.single().emulator)
    }

    @Test
    fun retroArchStatesAreFoundByTheRomsName() {
        retroArchGame()
        write("states/mGBA/Quest (USA).state1", under = ra)
        write("states/mGBA/Quest (USA) II.state2", under = ra)
        raSync()
        assertEquals("mgba", states.single().emulator)
    }

    @Test
    fun helperThatStopsMidRunAsksForRetry() {
        write(gci)
        helperGone = true
        assertIs<BackupOutcome.Retry>(assertIs<SyncResult.Ran>(sync()).outcome)
        assertEquals(emptyList(), saves)
    }

    @Test
    fun backupOnlyNeverPulls() {
        write(gci)
        remoteSaves =
            listOf(
                RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 7, "dolphin_standalone", "dev-2"),
            )
        sync(twoWay = twoWay())
        assertEquals(0, listings)
        assertEquals("Thor", saves.single().slot)
        assertEquals(emptyList(), restored)
    }

    @Test
    fun glanceFindsChangedSavesWithoutHashingOrWaiting() {
        write(gci)
        write("StateSaves/GSHE01.s01", "state")
        sync()
        val sync = glanceSync()
        val unchanged = runBlocking { sync.glance(pkg, access) }
        assertEquals(listOf(7), unchanged?.targets?.map { it.romId })
        assertEquals(root.path, unchanged?.run?.saveRoot)
        assertEquals(dolphin, unchanged?.run?.definition)
        assertEquals(emptyList(), unchanged?.plan?.collect)
        assertEquals(
            setOf(gci),
            unchanged
                ?.plan
                ?.entries
                ?.values
                ?.flatMap { it.keys }
                ?.toSet(),
        )
        File(root, gci).apply { writeText("newer save") }.setLastModified(System.currentTimeMillis() + 60_000)
        val identifiedBefore = identified
        val sleepsBefore = sleeps.size
        val changed = runBlocking { sync.glance(pkg, access) }
        assertEquals(listOf(7), changed?.plan?.collect?.map { it.romId })
        assertEquals(emptyList(), changed?.plan?.states)
        assertEquals(identifiedBefore, identified)
        assertEquals(sleepsBefore, sleeps.size)
        assertEquals(null, runBlocking { sync.glance("org.other.emulator", access) })
    }

    @Test
    fun uploadsTheSaveOfAMatchedGame() {
        write(gci)
        write("Config/Dolphin.ini", "[General]\nISOPath0 = /games\n")
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync())
        assertEquals(7, saves.single().romId)
        val request = requests.single()
        assertEquals(gshe, request.game)
        assertEquals(root.path, request.saveRoot)
        assertEquals(disc.path, request.contentPath)
        assertEquals(listOf(gci), request.listing)
        assertEquals(mapOf("SlotA" to "8"), request.options)
        assertEquals(listOf(2_000L), sleeps)
    }

    @Test
    fun optionsComeFromTheEmulatorsSettings() {
        write(gci)
        write("Config/Dolphin.ini", "[Core]\nSlotA = 1\n")
        sync()
        assertEquals(mapOf("SlotA" to "1"), requests.single().options)
    }

    @Test
    fun saveStatesAreBackedUp() {
        write("StateSaves/GSHE01.s01", "state")
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync())
        assertEquals("GSHE01.s01", states.single().fileName)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun unwatchedOrNotStartedIsSkipped() {
        settings.update { it.copy(watched = emptySet()) }
        assertEquals(SyncResult.Skipped(SkipReason.NOT_WATCHED), sync())
        settings.update { it.copy(watched = setOf(pkg), backupStarted = false) }
        assertEquals(SyncResult.Skipped(SkipReason.NOT_STARTED), sync())
        assertEquals(0, platformCalls)
    }

    @Test
    fun unknownPackageIsNotSupported() {
        settings.update { it.copy(watched = setOf("com.example.emu")) }
        assertEquals(SyncResult.Skipped(SkipReason.NOT_SUPPORTED), sync(forPackage = "com.example.emu"))
    }

    @Test
    fun keepsTheSaveRootItFound() {
        write(gci)
        sync()
        assertEquals(mapOf(pkg to root.path), records.read().saveRoots)
    }

    @Test
    fun profileQuestionKeepsTheChoices() {
        write(gci)
        answer = CollectResult.Refused("AMBIGUOUS", null, listOf("user1", "user2"))
        assertEquals(SyncResult.Ran(BackupOutcome.NeedsProfile(listOf("user1", "user2")), emptyList()), sync())
        assertEquals(mapOf(pkg to listOf("user1", "user2")), records.read().profileChoices)
    }

    @Test
    fun missingSaveRootIsReported() {
        assertEquals(
            SyncResult.Skipped(SkipReason.NO_SAVE_ROOT),
            sync(listOf(dolphin.copy(saveRoot = listOf(File(dir, "none").path)))),
        )
    }

    @Test
    fun saveRootNamedByTheEmulatorsFileWins() {
        val moved = File(dir, "moved").apply { mkdirs() }
        write(gci, under = moved)
        val pointer = File(dir, "memstick_dir.txt").apply { writeText(moved.path + "\n") }
        sync(listOf(dolphin.copy(saveRootFrom = SaveRootSource(pointer.path, SourceFormat.TEXT))))
        assertEquals(moved.path, requests.single().saveRoot)
    }

    @Test
    fun withoutTheEmulatorsFileTheUsualSaveRootIsUsed() {
        write(gci)
        val missing = File(dir, "memstick_dir.txt").path
        sync(listOf(dolphin.copy(saveRootFrom = SaveRootSource(missing, SourceFormat.TEXT))))
        assertEquals(dolphin.saveRoot.first(), requests.single().saveRoot)
    }

    private fun prefs(
        name: String,
        vararg strings: Pair<String, String>,
    ) = File(dir, name).apply {
        writeText(
            strings.joinToString("", "<map>", "</map>") { (key, value) -> "<string name=\"$key\">$value</string>" },
        )
    }

    @Test
    fun savesInTheEmulatorsGlobalFolderAreBackedUp() {
        val global = File(dir, "sd/saves/switch")
        write("47534845/main", under = global)
        val settings = prefs("peanuts.xml", "save_dir" to global.path)
        val folders = SaveFolders(global = SaveRootSource(settings.path, SourceFormat.PREFS_XML, "save_dir"))
        sync(listOf(dolphin.copy(layout = "peanuts", saveFolders = folders)))
        val request = requests.single()
        assertEquals(listOf("saves/47534845/main"), request.listing.filter { it.startsWith("saves/") })
        assertEquals(mapOf("saves" to global.path), request.redirects)
    }

    @Test
    fun aGamesOwnFolderIsBackedUpAsItsSaves() {
        val picked = File(dir, "sd/mine/gshe")
        write("main", under = picked)
        val settings = prefs("launcher.xml", "folder_save_47534845" to picked.path)
        val folders = SaveFolders(perGame = PerGameFolders(settings.path, "folder_save_"))
        sync(listOf(dolphin.copy(layout = "peanuts", saveFolders = folders)))
        assertEquals(listOf("saves/47534845/main"), requests.single().listing.filter { it.startsWith("saves/") })
    }

    @Test
    fun severalRomsNeedAnAnswer() {
        roms = mutableListOf(rom(7, "47534845"), rom(8, "47534845"))
        write(gci)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(0, 0), listOf(disc.path)), sync())
        assertEquals(emptyList(), requests)
    }

    @Test
    fun gameNotInRommIsLeftAlone() {
        roms = mutableListOf()
        write(gci)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList()), sync())
        assertEquals(emptyList(), requests)
    }

    @Test
    fun libraryAndCatalogRefreshOncePerDay() {
        sync()
        assertEquals(1, platformCalls)
        assertEquals(1, identified)
        File(games, "Another Disc (USA).iso").writeText("another")
        sync()
        assertEquals(1, platformCalls)
        assertEquals(1, identified)
        now += DAY
        sync()
        assertEquals(2, platformCalls)
        assertEquals(2, identified)
    }

    @Test
    fun catalogFailureFallsBackToTheCache() {
        sync()
        now += DAY
        catalogFailure = RommException.Unreachable(IOException("down"))
        write(gci)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync())
        assertEquals(10 * DAY, stores.times.read().catalogMs)
    }

    @Test
    fun gamesHashedToMatchAreKeptInTheLibrary() {
        identities.clear()
        roms = mutableListOf(rom(9, null, hashes = setOf(FileHasher.hash(disc).md5)))
        sync(hashLimit = 0)
        val kept = library.read().games.single()
        assertNotNull(kept.hashes)
    }

    @Test
    fun cardNamedByTitleGivesTheTitleAsContentPath() {
        val station = File(dir, "duckstation").apply { mkdirs() }
        val chd = File(games, "Final Fantasy VII (Disc 1).chd").apply { writeText("ff7") }
        identities[chd.name] = GameIdentity("psx", "SCUS-94163", "SCUS-94163", "SCUS-94163", 0)
        roms = mutableListOf(rom(11, "SCUS-94163", platform = "psx"))
        write("memcards/Final Fantasy VII_1.mcd", under = station)
        cards["memcards/Final Fantasy VII_1.mcd"] = listOf("SCUS-94163")
        val duckstation =
            EmulatorDefinition(
                "duckstation",
                "DuckStation",
                listOf("com.github.stenzek.duckstation"),
                "duckstation",
                listOf("psx"),
                mapOf("psx" to listOf("chd")),
                listOf(station.path),
                cardsNamedByTitle = true,
            )
        settings.update { it.copy(watched = setOf("com.github.stenzek.duckstation")) }
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        assertEquals("Final Fantasy VII.cue", requests.single().contentPath)
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
