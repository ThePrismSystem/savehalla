package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.withConflict
import io.github.theprismsystem.savehalla.core.definitions.GameSettingsFiles
import io.github.theprismsystem.savehalla.core.definitions.GameSettingsNaming
import io.github.theprismsystem.savehalla.core.definitions.PerGameFolders
import io.github.theprismsystem.savehalla.core.definitions.Place
import io.github.theprismsystem.savehalla.core.definitions.SaveFolders
import io.github.theprismsystem.savehalla.core.definitions.SaveRootSource
import io.github.theprismsystem.savehalla.core.definitions.Setting
import io.github.theprismsystem.savehalla.core.definitions.SettingFormat
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class EmulatorSyncTest : EmulatorSyncFixture() {
    /** Another file that matches the disc's RomM game, both by name, with a save of its own. */
    private fun hack(): File {
        val file = File(games, "SaveHalla Disc (Hack) (USA).iso").apply { writeText("hack") }
        identities[file.name] = GameIdentity("gamecube", "4748414b", "GHAK", "GHAK", 0)
        roms = mutableListOf(rom(7, null).copy(name = "SaveHalla Disc"))
        write("GC/USA/Card A/01-GHAK-SaveHalla.gci", "the hack's")
        return file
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
                "open. Saves there may not be backed up. Two-way sync and your save states " +
                "wait until it can read them all.",
            result.fallback,
        )
        // Nor does the launch check offer RomM's save.
        assertEquals(emptyList(), runBlocking { glanceSync().glance(pkg, access).seen })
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
                profileFrom = Setting("{root}/config.yml", SettingFormat.YAML, "user-id"),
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
        assertEquals("Thor (dev-1) $pkg", saves.single().slot)
        assertEquals(emptyList(), restored)
    }

    @Test
    fun glanceFindsChangedSavesWithoutHashingOrWaiting() {
        write(gci)
        write("StateSaves/GSHE01.s01", "state")
        sync()
        val sync = glanceSync()
        val unchanged = runBlocking { sync.glance(pkg, access).seen }.single()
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
        val changed = runBlocking { sync.glance(pkg, access).seen }.single()
        assertEquals(listOf(7), changed.plan.collect.map { it.romId })
        assertEquals(emptyList(), changed.plan.states)
        assertEquals(identifiedBefore, identified)
        assertEquals(sleepsBefore, sleeps.size)
        assertEquals(emptyList(), runBlocking { sync.glance("org.other.emulator", access).seen })
    }

    @Test
    fun glanceHasAGameOnlyRommHasASaveOf() {
        write("GC/USA/Card A/01-GZLE-other.gci")
        sync()
        val sync = glanceSync()
        assertEquals(emptyList(), runBlocking { sync.glance(pkg, access).seen }.flatMap { it.targets })
        // Another device played it since. The launch check asks RomM just before.
        catalogStore.update { it.copy(saved = setOf(7)) }
        val glance = runBlocking { sync.glance(pkg, access).seen }.single()
        assertEquals(listOf(7), glance.targets.map { it.romId })
        assertEquals(emptyMap(), glance.plan.entries.filterValues { it.isNotEmpty() })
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
        // It waited a moment for the emulator's last writes before reading.
        assertEquals(1, sleeps.size)
        assertTrue(sleeps.single() > 0)
    }

    @Test
    fun aGamesOwnSettingsChangeItsOptions() {
        write(gci)
        write("Config/Dolphin.ini", "[Core]\nSlotA = 8\n")
        write("GameSettings/GSHE01.ini", "[Core]\nSlotA = 1\n")
        // Anything else in the folder isn't a game's settings.
        write("GameSettings/readme.txt", "[Core]\nSlotA = 8\n")
        File(root, "GameSettings/old").mkdirs()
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
        assertEquals("Couldn't read GSHE01.s01", records.read().game(pkg, disc.path)?.problem)
    }

    @Test
    fun aStateThatReadsAgainClearsItsError() {
        write("StateSaves/GSHE01.s01", "state")
        unreadable += "GSHE01.s01"
        sync()
        unreadable.clear()
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync())
        assertEquals(null, records.read().game(pkg, disc.path)?.problem)
    }

    @Test
    fun onlyTheSurestOfTwoFilesOfOneRommGameSyncs() {
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write(gci, "mine")
        val hack = hack()
        stores.answers.update { it.with(disc.path, 7) }
        val result = assertIs<SyncResult.Ran>(sync(twoWay = twoWay()))
        assertEquals(BackupOutcome.Done(1, 0), result.outcome)
        assertEquals(listOf(disc.path), requests.map { it.contentPath })
        // The other has a save too, so the player hears that it isn't backed up.
        assertEquals(listOf(hack.path), result.needsAnswer)
    }

    @Test
    fun twoEqualFilesOfOneRommGameWaitForThePlayer() {
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write(gci, "mine")
        val hack = hack()
        remoteSaves =
            listOf(
                RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 7, "dolphin_standalone", "dev-2"),
            )
        records.update {
            it.withConflict(Conflict(hack.path, 7, pkg)).withConflict(Conflict("/g/else.iso", 9, pkg))
        }
        val result = assertIs<SyncResult.Ran>(sync(twoWay = twoWay()))
        assertEquals(setOf(disc.path, hack.path), result.needsAnswer.toSet())
        assertEquals(emptyList(), saves)
        assertEquals(emptyList(), restored)
        assertEquals("mine", File(root, gci).readText())
        assertEquals(
            listOf("/g/else.iso"),
            records
                .read()
                .conflicts.values
                .map { it.path },
        )
        // Nor does the launch check offer one's save for the other.
        assertEquals(emptyList(), runBlocking { glanceSync().glance(pkg, access).seen }.flatMap { it.targets })
        stores.answers.update { it.insteadOfOthers(disc.path, 7) }
        assertEquals(listOf(hack.path), assertIs<SyncResult.Ran>(sync()).needsAnswer)
    }

    @Test
    fun aSecondFileWithoutSavesIsLeftOutQuietly() {
        write(gci, "mine")
        hack()
        File(root, "GC/USA/Card A/01-GHAK-SaveHalla.gci").delete()
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync())
        assertEquals(listOf(disc.path), requests.map { it.contentPath })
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
    fun missingSaveRootIsReported() {
        val moved = listOf(dolphin.copy(saveRoot = listOf(File(dir, "none").path)))
        // Never started, so there is no folder yet.
        assertEquals(SyncResult.Skipped(SkipReason.NO_SAVE_ROOT), sync(moved))
        assertEquals(setOf(pkg), records.read().notSetUp)
        write(gci)
        sync()
        assertEquals(emptySet(), records.read().notSetUp)
        // One that is gone is a problem to tell of.
        assertFailsWith<IOException> { sync(moved) }
        assertEquals(emptySet(), records.read().notSetUp)
    }

    @Test
    fun saveRootNamedByTheEmulatorsFileWins() {
        val moved = File(dir, "moved").apply { mkdirs() }
        write(gci, under = moved)
        val pointer = File(dir, "memstick_dir.txt").apply { writeText(moved.path + "\n") }
        sync(listOf(dolphin.copy(saveRootFrom = listOf(SaveRootSource(Setting(pointer.path, SettingFormat.TEXT))))))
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
        // The player answers "Which game" again. Sigil, keeping its state per platform, sees no
        // change.
        stores.answers.update { it.with(disc.path, 8) }
        answer = CollectResult.Collected("save.gci", "content", SaveChange.UNCHANGED, byteArrayOf(1))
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
        // Sigil's state says what A has. On B every save starts over. The save root stays.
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
        val definition = dolphin.copy(saveRootFrom = listOf(SaveRootSource(Setting(pointer.path, SettingFormat.TEXT))))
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
        val definition =
            withFolders.copy(
                saveRootFrom = listOf(SaveRootSource(Setting(pointer.path, SettingFormat.TEXT))),
            )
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
        sync(listOf(dolphin.copy(saveRootFrom = listOf(SaveRootSource(Setting(missing, SettingFormat.TEXT))))))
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
        val source = SaveRootSource(Setting(settings.path, SettingFormat.PREFS, key = "save_dir"))
        val folders = SaveFolders(listOf(Place("saves", listOf(source))))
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
    fun aLookAskedForDuringASyncIsNotLost() {
        write(gci)
        val folders = GameFolders(settings, stores.times)
        val more = File(dir, "more").also { it.mkdirs() }
        onClock = { folders.add(more.path) }
        sync()
        assertEquals(0, stores.times.read().libraryMs)
        onClock = {}
        sync()
        assertEquals(now, stores.times.read().libraryMs)
    }

    @Test
    fun libraryAndCatalogRefreshOncePerDay() {
        sync()
        assertEquals(1, platformCalls)
        assertEquals(1, library.read().games.size)
        File(games, "Another Disc (USA).iso").writeText("another")
        sync()
        assertEquals(1, platformCalls)
        assertEquals(1, library.read().games.size)
        now += DAY
        sync()
        assertEquals(2, platformCalls)
        assertEquals(2, library.read().games.size)
    }

    @Test
    fun unavailableGameFolderIsScannedAgainNextSync() {
        val card = File(dir, "card").apply { mkdirs() }
        settings.update { it.copy(gameFolders = it.gameFolders + card.path) }
        card.delete()
        sync()
        assertEquals(1, library.read().games.size)
        // Not a day later: the scan didn't count, so the next sync scans again and finds the card's game.
        card.mkdirs()
        File(card, "Another Disc (USA).iso").writeText("another")
        sync()
        assertEquals(2, library.read().games.size)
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
    fun aNewlyWatchedEmulatorRommCantListForLeavesTheOthersSyncing() {
        sync()
        val newcomer = dolphin.copy(id = "ppsspp", packages = listOf("org.ppsspp.ppsspp"), platforms = listOf("psp"))
        settings.update { it.copy(watched = setOf(pkg, "org.ppsspp.ppsspp")) }
        catalogFailure = RommException.Unreachable(IOException("down"))
        write(gci)
        // Dolphin's games are in the copy, so only the newcomer's own run has to wait for RomM.
        assertEquals(SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList()), sync(listOf(dolphin, newcomer)))
    }

    @Test
    fun rommRefusingTheTokenBeforeAnyUploadSignsOut() {
        catalogFailure = RommException.Unauthorized()
        write(gci)
        assertEquals(SyncResult.Ran(BackupOutcome.SignedOut, emptyList()), sync())
    }

    @Test
    fun gamesHashedToMatchAreKeptInTheLibrary() {
        identities.clear()
        roms = mutableListOf(rom(9, null, hashes = setOf(FileHasher.hash(disc).md5)))
        write(gci)
        sync(hashLimit = 0)
        val kept = library.read().games.single()
        assertEquals(FileHasher.hash(disc), kept.hashes)
        // Kept, they match RomM's game on the next run without hashing the file again.
        val matched = Matcher { error("hashed again") }.match(kept, RommCatalog(roms), MatchAnswers())
        assertEquals(9, (matched as? MatchResult.Matched)?.rom?.id)
    }

    @Test
    fun glanceSkipsWhatASyncSkips() {
        write(gci)
        sync()
        val sync = glanceSync()
        settings.update { it.copy(watched = emptySet()) }
        assertEquals(emptyList(), runBlocking { sync.glance(pkg, access).seen })
        settings.update { it.copy(watched = setOf(pkg)) }
        root.deleteRecursively()
        assertEquals(emptyList(), runBlocking { sync.glance(pkg, access).seen })
    }

    /** Alpha.2 recorded a state by its slot alone. */
    @Test
    fun aStateRecordedByItsSlotIsNotUploadedAgain() {
        write("StateSaves/GSHE01.s01", "state")
        sync()
        states.clear()
        val key = GameKey(pkg, disc.path)
        val record = records.read().games.getValue(key)
        val kept = record.states.values.single()
        records.update {
            val old =
                record.copy(
                    states = emptyMap(),
                    stateHashes = mapOf(1 to kept.sha256, 3 to "of a state that's gone"),
                    stateRemoteHashes = mapOf(1 to checkNotNull(kept.version)),
                )
            it.copy(games = mapOf(key to old))
        }
        sync()
        assertEquals(emptyList(), states)
        // Such a record doesn't say which folder the state was in.
        assertEquals(
            record.states.mapValues { it.value.copy(folder = null) },
            records
                .read()
                .games
                .getValue(key)
                .states,
        )
        assertEquals(
            emptyMap(),
            records
                .read()
                .games
                .getValue(key)
                .stateHashes,
        )
    }

    @Test
    fun aSaveThatKeepsChangingIsNeverReplaced() {
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write(gci)
        sync(twoWay = twoWay())
        remoteSaves =
            listOf(RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 7, dolphin.layout, "dev-2"))
        var writes = 0
        onSleep = { write(gci, "progress".repeat(++writes)) }
        sync(twoWay = twoWay())
        // The wait gives up after a minute. The save differs from the last sync, so the player is
        // asked.
        assertTrue(writes > 1)
        assertEquals(emptyList(), restored)
        assertEquals("progress".repeat(writes), File(root, gci).readText())
        assertEquals(1, records.read().conflicts.size)
    }
}
