package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GameSettingsFiles
import io.github.theprismsystem.savehalla.core.definitions.GameSettingsNaming
import io.github.theprismsystem.savehalla.core.definitions.PerGameFolders
import io.github.theprismsystem.savehalla.core.definitions.SaveFolders
import io.github.theprismsystem.savehalla.core.definitions.SaveRootSource
import io.github.theprismsystem.savehalla.core.definitions.SourceFormat
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmulatorSyncTest : EmulatorSyncFixture() {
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
    fun truncatedWalkPlansNoPulls() {
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write(gci, "mine")
        sync(twoWay = twoWay())
        remoteSaves =
            listOf(
                RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 7, "dolphin_standalone", "dev-2"),
            )
        truncateWalks = true
        val result = assertIs<SyncResult.Ran>(sync(twoWay = twoWay()))
        assertEquals(0, result.pulled)
        assertEquals(emptyList(), restored)
        assertEquals("mine", File(root, gci).readText())
        assertEquals(
            "SaveHalla couldn't read every file in ${root.path}. It reads up to 20,000 and skips any it can't " +
                "open. Saves there may not be backed up, and two-way sync waits until it can read them all.",
            result.fallback,
        )
        // Nor does the launch check offer RomM's save.
        assertEquals(emptyList(), runBlocking { glanceSync().glance(pkg, access) })
    }

    @Test
    fun checkSkipsAnEmulatorThatIsRunning() {
        write(gci)
        // The six-hourly check: an open emulator may be halfway through writing its save.
        assertEquals(SyncResult.Skipped(SkipReason.RUNNING), sync(unlessRunning = { it == pkg }))
        assertEquals(emptyList(), saves)
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync(unlessRunning = { false }))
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
        assertEquals("Thor (dev-1)", saves.single().slot)
        assertEquals(emptyList(), restored)
    }

    @Test
    fun glanceFindsChangedSavesWithoutHashingOrWaiting() {
        write(gci)
        write("StateSaves/GSHE01.s01", "state")
        sync()
        val sync = glanceSync()
        val unchanged = runBlocking { sync.glance(pkg, access) }.single()
        assertEquals(listOf(7), unchanged.targets.map { it.romId })
        assertEquals(root.path, unchanged.run.saveRoot)
        assertEquals(dolphin, unchanged.run.definition)
        assertEquals(emptyList(), unchanged.plan.collect)
        assertEquals(
            setOf(gci),
            unchanged
                .plan
                .entries
                .values
                .flatMap { it.keys }
                .toSet(),
        )
        File(root, gci).apply { writeText("newer save") }.setLastModified(System.currentTimeMillis() + 60_000)
        val identifiedBefore = identified
        val sleepsBefore = sleeps.size
        val changed = runBlocking { sync.glance(pkg, access) }.single()
        assertEquals(listOf(7), changed.plan.collect.map { it.romId })
        assertEquals(emptyList(), changed.plan.states)
        assertEquals(identifiedBefore, identified)
        assertEquals(sleepsBefore, sleeps.size)
        assertEquals(emptyList(), runBlocking { sync.glance("org.other.emulator", access) })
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
    fun aGamesOwnSettingsChangeItsOptions() {
        write(gci)
        write("Config/Dolphin.ini", "[Core]\nSlotA = 8\n")
        write("GameSettings/GSHE01.ini", "[Core]\nSlotA = 1\n")
        sync(listOf(dolphin.copy(gameSettings = GameSettingsFiles("GameSettings", GameSettingsNaming.DOLPHIN))))
        assertEquals(mapOf("SlotA" to "1"), requests.single().options)
    }

    @Test
    fun anEmptyFirstRootIsPassedOverWhenTheEmulatorDoes() {
        write(gci)
        val empty = File(dir, "empty").apply { mkdirs() }
        sync(listOf(dolphin.copy(saveRoot = listOf(empty.path, root.path))).map { it.copy(skipEmptyRoots = true) })
        assertEquals(root.path, requests.firstOrNull()?.saveRoot)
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
    fun oneUnreadableStateFailsOnlyItsGame() {
        val other = File(games, "Other Disc (USA).iso").apply { writeText("other") }
        identities[other.name] = GameIdentity("gamecube", "47414c45", "GALE", "GALE", 0)
        roms += rom(8, "47414c45")
        write("StateSaves/GSHE01.s01", "state")
        write("StateSaves/GALE01.s01", "other state")
        unreadable += "GSHE01.s01"
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync())
        assertEquals(listOf("GALE01.s01"), states.map { it.fileName })
        assertEquals("Couldn't read GSHE01.s01", records.read().game(pkg, disc.path)?.lastError)
    }

    @Test
    fun aStateThatReadsAgainClearsItsError() {
        write("StateSaves/GSHE01.s01", "state")
        unreadable += "GSHE01.s01"
        sync()
        unreadable.clear()
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync())
        assertEquals(null, records.read().game(pkg, disc.path)?.lastError)
    }

    @Test
    fun pendingPutBackGoesBackBeforePlanning() {
        write(gci, "before the restore")
        val kept =
            runBlocking {
                SafetyCopies(File(dir, "safety"), { now }).keep(disc.path, root.path, listOf(gci)) { path, into ->
                    File(path).copyTo(into)
                }
            }
        write(gci, "half written")
        records.update {
            it.withGame(disc.path, 7, pkg) { record -> record.copy(pendingPutBack = kept?.path, lastError = "x") }
        }
        sync(twoWay = twoWay())
        assertEquals("before the restore", File(root, gci).readText())
        assertNull(records.read().game(pkg, disc.path)?.pendingPutBack)
    }

    @Test
    fun gameWaitingForItsPutBackIsNotUploaded() {
        write(gci, "half written")
        records.update {
            it.withGame(disc.path, 7, pkg) { record -> record.copy(pendingPutBack = File(dir, "gone").path) }
        }
        assertEquals(SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList()), sync(twoWay = twoWay()))
        assertEquals(emptyList(), saves)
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
    fun rematchedGameUploadsInBackupOnly() = rematchedGameUploads(twoWay = null)

    @Test
    fun rematchedGameUploadsInTwoWay() = rematchedGameUploads(twoWay())

    private fun rematchedGameUploads(twoWay: TwoWay?) {
        if (twoWay != null) settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write(gci)
        roms = mutableListOf(rom(7, "47534845"), rom(8, "47534845"))
        stores.answers.update { it.with(disc.path, 7) }
        sync(twoWay = twoWay)
        assertEquals(listOf(7), saves.map { it.romId })
        saves.clear()
        // The player answers "Which game" again; sigil, keeping its state per platform, sees no change.
        stores.answers.update { it.with(disc.path, 8) }
        answer = CollectResult.Collected("save.gci", "content", "identity", false, byteArrayOf(1), 4)
        sync(twoWay = twoWay)
        assertEquals(listOf(8), saves.map { it.romId })
    }

    @Test
    fun firstSyncOnANewServerUsesItsIds() {
        write(gci)
        stores.answers.update { it.with(disc.path, 7) }
        sync()
        assertEquals(listOf(7), saves.map { it.romId })
        saves.clear()
        // Server B: ID 7 is another game there, and this one is 9. Less than a day has passed.
        roms = mutableListOf(rom(7, "41414141"), rom(9, "47534845"))
        now += DAY / 2
        assertTrue(records.read().sigilState.isNotEmpty())
        stores.forgetServer(JsonFileStore(File(dir, "catalog.json"), CatalogCache.serializer()) { CatalogCache() })
        // Sigil's state says what A has; on B every save starts over. The save root stays.
        assertEquals(emptyMap(), records.read().sigilState)
        assertEquals(mapOf(pkg to root.path), records.read().saveRoots)
        sync()
        assertEquals(listOf(9), saves.map { it.romId })
    }

    @Test
    fun removedCardBlocksPullsAndSaysSo() {
        write(gci)
        sync()
        val removed = File(dir, "card removed")
        root.renameTo(removed)
        remoteSaves =
            listOf(
                RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 7, "dolphin_standalone", "dev-2"),
            )
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        val error = assertFailsWith<IOException> { sync(twoWay = twoWay()) }
        assertEquals("Can't find Dolphin's saves. Last time they were in ${root.path}", error.message)
        assertEquals(emptyList(), restored)
        assertTrue(File(removed, gci).exists())
        assertEquals(mapOf(pkg to root.path), records.read().saveRoots)
    }

    @Test
    fun namedRootOnARemovedCardIsAnErrorEvenWithTheDefaultThere() {
        write(gci)
        val card = File(dir, "sdcard").apply { mkdirs() }
        write(gci, under = card)
        val pointer = File(dir, "memstick_dir.txt").apply { writeText(card.path + "\n") }
        val definition = dolphin.copy(saveRootFrom = SaveRootSource(pointer.path, SourceFormat.TEXT))
        sync(listOf(definition))
        assertEquals(mapOf(pkg to card.path), records.read().saveRoots)
        card.renameTo(File(dir, "card removed"))
        remoteSaves =
            listOf(
                RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 7, "dolphin_standalone", "dev-2"),
            )
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        val error = assertFailsWith<IOException> { sync(listOf(definition), twoWay = twoWay()) }
        assertEquals("Can't find Dolphin's saves. Its settings point to ${card.path}", error.message)
        assertEquals(emptyList(), restored)
        assertEquals(mapOf(pkg to card.path), records.read().saveRoots)
    }

    @Test
    fun failedSettingsReadKeepsTheLastRoot() {
        val moved = File(dir, "moved").apply { mkdirs() }
        write(gci, under = moved)
        write("Config/Dolphin.ini", "[General]\nISOPaths = 1\nISOPath0 = ${games.path}\n", under = moved)
        val pointer = File(dir, "memstick_dir.txt").apply { writeText(moved.path + "\n") }
        val definition = withFolders.copy(saveRootFrom = SaveRootSource(pointer.path, SourceFormat.TEXT))
        sync(listOf(definition))
        val before = records.read().saveRoots to settings.read().emulatorFolders
        unreadable += pointer.name
        assertFailsWith<IOException> { sync(listOf(definition)) }
        assertEquals(before, records.read().saveRoots to settings.read().emulatorFolders)
        assertEquals(mapOf(pkg to moved.path), records.read().saveRoots)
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
    fun unavailableGameFolderIsScannedAgainNextSync() {
        val card = File(dir, "card").apply { mkdirs() }
        settings.update { it.copy(gameFolders = it.gameFolders + card.path) }
        card.delete()
        sync()
        assertEquals(1, identified)
        // Not a day later: the scan didn't count, so the next sync scans again and finds the card's game.
        card.mkdirs()
        File(card, "Another Disc (USA).iso").writeText("another")
        sync()
        assertEquals(2, identified)
        assertEquals(emptySet(), stores.library.read().unavailable)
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
    fun glanceSkipsWhatASyncSkips() {
        write(gci)
        sync()
        val sync = glanceSync()
        settings.update { it.copy(watched = emptySet()) }
        assertEquals(emptyList(), runBlocking { sync.glance(pkg, access) })
        settings.update { it.copy(watched = setOf(pkg)) }
        root.deleteRecursively()
        assertEquals(emptyList(), runBlocking { sync.glance(pkg, access) })
    }

    @Test
    fun glanceFindsAGameOnItsMemoryCard() {
        val duckstation = duckstationWithACard()
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        val seen = runBlocking { glanceSync(listOf(duckstation)).glance("com.github.stenzek.duckstation", access) }
        assertEquals(
            setOf("memcards/Final Fantasy VII_1.mcd"),
            seen
                .single()
                .plan.entries.values
                .flatMap { it.keys }
                .toSet(),
        )
    }

    private fun duckstationWithACard(): EmulatorDefinition {
        val station = File(dir, "duckstation").apply { mkdirs() }
        val chd = File(games, "Final Fantasy VII (Disc 1).chd").apply { writeText("ff7") }
        identities[chd.name] = GameIdentity("psx", "SCUS-94163", "SCUS-94163", "SCUS-94163", 0)
        roms = mutableListOf(rom(11, "SCUS-94163", platform = "psx"))
        write("memcards/Final Fantasy VII_1.mcd", under = station)
        cards["memcards/Final Fantasy VII_1.mcd"] = listOf("SCUS-94163")
        settings.update { it.copy(watched = setOf("com.github.stenzek.duckstation")) }
        return EmulatorDefinition(
            "duckstation",
            "DuckStation",
            listOf("com.github.stenzek.duckstation"),
            "duckstation",
            listOf("psx"),
            mapOf("psx" to listOf("chd")),
            listOf(station.path),
            cardsNamedByTitle = true,
        )
    }

    @Test
    fun duckStationReadsAGamesCardTypeFromItsMovedSettingsFolder() {
        val station = File(dir, "duckstation")
        val moved = File(dir, "sd/gamesettings").apply { mkdirs() }
        val duckstation =
            DefinitionLoader.loadAll().single { it.id == "duckstation" }.copy(saveRoot = listOf(station.path))
        duckstationWithACard()
        write(
            "settings.ini",
            "[MemoryCards]\nCard1Type = PerGameTitle\n\n[Folders]\nGameSettings = ${moved.path}\n",
            under = station,
        )
        File(moved, "SCUS-94163.ini").writeText("[MemoryCards]\nCard1Type = Shared\n")
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        assertEquals("Shared", requests.single().options["Card1Type"])
    }

    @Test
    fun duckStationFindsItsCardInAMovedFolder() {
        val station = File(dir, "duckstation")
        val moved = File(dir, "sd/cards").apply { mkdirs() }
        val duckstation =
            DefinitionLoader.loadAll().single { it.id == "duckstation" }.copy(saveRoot = listOf(station.path))
        duckstationWithACard()
        File(station, "memcards/Final Fantasy VII_1.mcd").delete()
        cards.remove("memcards/Final Fantasy VII_1.mcd")
        write("settings.ini", "[MemoryCards]\nDirectory = ${moved.path}\n", under = station)
        val card = File(moved, "Final Fantasy VII_1.mcd").apply { writeText("card") }
        // Sigil reads the card where it really is.
        cards[card.path] = listOf("SCUS-94163")
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        assertEquals(moved.path, requests.single().redirects["memcards"])
    }

    @Test
    fun duckStationGameUsesTheSharedCardItsSettingsName() {
        val station = File(dir, "duckstation")
        val duckstation =
            DefinitionLoader.loadAll().single { it.id == "duckstation" }.copy(saveRoot = listOf(station.path))
        duckstationWithACard()
        File(station, "memcards/Final Fantasy VII_1.mcd").delete()
        cards.remove("memcards/Final Fantasy VII_1.mcd")
        val own = File(dir, "sd/ff7.mcd").apply { parentFile.mkdirs() }.apply { writeText("card") }
        cards[own.path] = listOf("SCUS-94163")
        write("gamesettings/SCUS-94163.ini", "[MemoryCards]\nCard1Type = Shared\nCard1Path = ${own.path}\n", station)
        sync(listOf(duckstation), forPackage = "com.github.stenzek.duckstation")
        // Sigil reads a shared card by its usual name; for this game that is the card its settings name.
        val request = requests.single()
        assertEquals("Shared", request.options["Card1Type"])
        assertEquals(own.path, request.redirects["memcards/shared_card_1.mcd"])
    }

    @Test
    fun unreadableCardStopsTheRunBeforeAnyPull() {
        val duckstation = duckstationWithACard()
        val station = "com.github.stenzek.duckstation"
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        sync(listOf(duckstation), forPackage = station, twoWay = twoWay())
        remoteSaves =
            listOf(RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 11, "duckstation", "dev-2"))
        unreadableCards += "memcards/Final Fantasy VII_1.mcd"
        // Read as holding no games, the card's games would look saveless and be pulled over.
        assertFailsWith<IOException> { sync(listOf(duckstation), forPackage = station, twoWay = twoWay()) }
        assertEquals(emptyList(), restored)
    }

    @Test
    fun damagedCardBacksUpTheRestWithoutPulls() {
        val duckstation = duckstationWithACard()
        val station = "com.github.stenzek.duckstation"
        val crash = File(games, "Crash Bandicoot.chd").apply { writeText("crash") }
        identities[crash.name] = GameIdentity("psx", "SCUS-94900", "SCUS-94900", "SCUS-94900", 0)
        roms.add(rom(12, "SCUS-94900", platform = "psx"))
        write("memcards/Crash Bandicoot_1.mcd", under = File(dir, "duckstation"))
        cards["memcards/Crash Bandicoot_1.mcd"] = listOf("SCUS-94900")
        damagedCards += "memcards/Final Fantasy VII_1.mcd"
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        remoteSaves =
            listOf(RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 11, "duckstation", "dev-2"))
        // Retrying wouldn't mend the card, and stopping would leave every other game unbacked.
        val result = assertIs<SyncResult.Ran>(sync(listOf(duckstation), forPackage = station, twoWay = twoWay()))
        assertEquals(listOf(12), saves.map { it.romId })
        // Read as holding no games, the card's games would look saveless and be pulled over.
        assertEquals(emptyList(), restored)
        assertContains(checkNotNull(result.fallback), "memcards/Final Fantasy VII_1.mcd")
    }

    @Test
    fun cardNamedByTitleGivesTheTitleAsContentPath() {
        sync(listOf(duckstationWithACard()), forPackage = "com.github.stenzek.duckstation")
        assertEquals("Final Fantasy VII.cue", requests.single().contentPath)
    }
}
