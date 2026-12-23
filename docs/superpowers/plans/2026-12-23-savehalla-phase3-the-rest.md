# SaveHalla Phase 3 (the rest) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Finish the spec's Phase 3: matching by title, game folders read from emulator settings, the remaining emulators (Vita3K, aPS3e, ARMSX3, Cemu, XenDroid, Peanuts, RetroArch, with RetroArch's own RomM sync detected), versions and restore, pulls into shared memory cards, uploading games RomM doesn't have, the "Run script as Root" starter, and the Thor's bottom screen.

**Architecture:** Same two modules. `core` gains title matching, game folder sources and folder games in definitions, the new definitions, RetroArch's config reader, version listing and restore, the card merge pull, the game upload runner and the script starter's file. The helper gains one fixed operation (the boot script line). `app` gains the Versions screen, the upload setting and its sign-in, the script starter's setup step, and a `Presentation` on a second display.

**Tech Stack:** As Phase 2 (Kotlin 2.4.21, AGP 9.5.3, Compose with Material 3, kotlinx.serialization, coroutines, OkHttp 5.5.1, WorkManager, libsu, argosy-sigil 2.0.0). No new dependencies.

**Spec:** `docs/superpowers/specs/2026-12-22-savehalla-design.md` ("Phases" item 3 and the RetroArch paragraph after it). Earlier plans for conventions: `2026-12-22-savehalla-phase1-backup.md`, `2026-12-23-savehalla-phase2-two-way.md`.

Path shorthands as before: `core/`, `coreTest/`, `coreIt/`, `app/`, `appTest/`, `appDevice/`; `defs/` is `core/src/main/resources/emulators/`, `fixtures/` is `core/src/test/resources/fixtures/`. Gradle commands run in `android/`.

## Global Constraints

- Every Phase 1 and Phase 2 constraint still holds (IDs, checks, coverage, commits, text rules, colours, tiny synthetic test data, RomM 5.5.2, safety copies before any replacement, helper writes only inside `PathPolicy`).
- Emulator tags are sigil's layout IDs: `vita3k`, `aps3e`, `armsx3`, `cemu`, `xendroid`, `peanuts`, and for RetroArch the core's library name without `_libretro` (sigil's README, "a libretro core").
- Every definition fact has a line in its `sources`, and each new definition has a fixture folder test, as in Phase 1.
- Game files are only read. Uploading a game reads it and sends it; nothing in shared storage is written except the script starter's start file in `Download/SaveHalla/`.
- RomM scopes stay as Phase 1 unless the player turns on uploading games; only then does sign-in ask for `roms.write` and `tasks.run`.
- New UI text is exactly the Copy section's strings, after Impeccable's clarify pass and the full humanizer pass, in `android/app/src/main/res/values/strings.xml`.
- Syncthing is out of scope.

## Decisions

These settle what the spec leaves open or change a designer's call (the spec allows that); each is a ruling the final review weighs.

- The script starter runs the helper from the APK with the same `StartCommand` as the other two starters (starter id `script`). The spec's `/data/local/tmp` copy with a hash check doesn't protect the start file in `Download/`, which other apps can edit either way; the protection that does work is the app rewriting that file whenever its line differs, and the boot line living in `/data/boot_start.sh`, which only root can write.
- Restoring a version doesn't store sigil's state for it, so the next sync sees a changed save and uploads it: the restored version becomes the newest in RomM and other devices get it. Restore needs the emulator closed.
- The Versions screen lists save versions in the slot the game syncs with (`autosave` in two-way sync, the device's slot in backup only). States keep their slots and aren't listed.
- Uploading games asks for a new sign-in with `roms.write` and `tasks.run` when the player turns the setting on; the setting stays off until that sign-in succeeds. Without `tasks.run` (RomM grants it to admins), the uploaded file waits for RomM's next scan.
- Title matching compares the file name and the RomM game's file name after removing tags in brackets and punctuation, on the same platform. A region tag on both sides must agree.
- A folder game (a Vita app folder, a PS3 game folder) is one game whose path is the folder; it isn't hashed and matches by its ID or title.
- On a device with a second display that takes presentations, the Status screen's right-hand column moves to that display. Nothing changes on one screen.

## Review Focus

1. Restoring a version while the emulator runs: refused with the "close it first" message, nothing written. Test: Task 6, `restoreRefusedWhileTheEmulatorRuns`.
2. A merge into a shared card fails (RomM refuses, network drops, the write fails): the card is as it was, or the safety copy is back, and the game notes the error. Test: Task 7, `failedMergeLeavesTheCardAlone` and `failedCardWritePutsTheSafetyCopyBack`.
3. A game upload is interrupted: RomM's upload session is cancelled, nothing half-written stays in RomM, and the game is tried again on the next run. Test: Task 8, `interruptedUploadCancelsTheSession`.
4. Title matching across regions and revisions: `Mario Kart (USA)` doesn't match a RomM game tagged Europe; two RomM games with the same title ask "Which game is this?". Test: Task 1, `titleMatchKeepsRegionsApart` and `sameTitleTwiceAsks`.
5. RetroArch's cloud sync points at another server, or covers saves but not states: SaveHalla still syncs what RetroArch doesn't cover with this RomM. Test: Task 5, `syncToAnotherServerIsIgnored` and `statesStillSyncWhenRetroArchCoversSaves`.

---

### Task 1: Matching by title

**Files:**

- Modify: `core/match/Matcher.kt`, `core/romm/RommModels.kt` (no change to `CatalogRom` fields), `app/ui/games/GamesScreen.kt` (the match note)
- Create: `core/match/TitleKey.kt`
- Test: `coreTest/match/TitleKeyTest.kt`, `coreTest/match/MatcherTest.kt`

**Interfaces:**

- Produces: `MatchedBy.TITLE`; `object TitleKey { fun of(name: String): String; fun regions(name: String): Set<String> }`. `of` lower-cases, drops `(...)` and `[...]` groups and the extension, turns `&` into `and`, removes every character that isn't a letter or digit, and drops a leading `the`. `regions` returns the names in brackets that are regions (`USA`, `Europe`, `Japan`, `World`, `Korea`, `Asia`, `Australia`, `Brazil`, `China`, `France`, `Germany`, `Italy`, `Spain`, `UK`; comma-separated lists split), lower-cased.
- Matcher order becomes answer, hash, ID (with the late hash), then title: a title match is a RomM game on the same platform whose `TitleKey.of(name ?: fsName)` or `TitleKey.of(fsName)` equals the file's key, and whose regions (`CatalogRom.regions` plus `TitleKey.regions(fsName)`) overlap the file's, when both sides name any.

- [ ] **Step 1: Write the failing tests**

`TitleKeyTest`: `of("The Legend of Zelda - Ocarina of Time (USA) (Rev 1).z64") == "legendofzeldaocarinaoftime"`, `of("Ratchet & Clank [!].iso") == "ratchetandclank"`, `regions("Mario Kart (USA, Europe).iso") == setOf("usa", "europe")`, `regions("Game (Rev 1).iso") == emptySet()`.
`MatcherTest`: `matchesByTitleWhenHashAndIdDont` (`Matched(rom, TITLE)`), `titleMatchKeepsRegionsApart` (local `(USA)`, RomM `regions = ["Europe"]` → `NotInRomm`), `sameTitleTwiceAsks` (two RomM games, same key, no regions → `Several`), `titleOnlyOnTheSamePlatform`, `idStillWinsOverTitle`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*TitleKeyTest' --tests '*MatcherTest'`
Expected: FAIL (no `TitleKey`, no `TITLE`).

- [ ] **Step 3: Implement** `TitleKey` and the title step. The Games screen's match note gets `games_matched_by_title` for `TITLE`.

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(match): match games by title as the last step`

---

### Task 2: Game folders from emulator settings, and folder games

**Files:**

- Modify: `core/definitions/EmulatorDefinition.kt`, `core/definitions/SaveRootSource.kt`, `core/library/LibraryScanner.kt`, `core/sync/EmulatorSync.kt` (library refresh), `defs/dolphin.json`, `defs/duckstation.json`, `defs/pcsx2.json`, `defs/eden.json`, `defs/azahar.json`, `defs/ppsspp.json`, `app/ui/settings/SettingsScreen.kt`
- Create: `core/definitions/GameFolderSource.kt`, `core/library/EmulatorFolders.kt`
- Test: `coreTest/definitions/GameFolderSourceTest.kt`, `coreTest/library/LibraryScannerTest.kt`, `coreTest/library/EmulatorFoldersTest.kt`, `coreTest/definitions/DefinitionFixturesTest.kt`

**Interfaces:**

- Produces:
  - `SourceFormat.INI` (`ini`) and `SourceFormat.XML_LIST` (`xml-list`) beside the existing two.
  - `@Serializable data class GameFolderSource(val file: String, val format: SourceFormat, val section: String? = null, val keyPattern: String? = null, val element: String? = null) { fun read(text: String): List<String> }`. `ini`: every value in `section` whose key matches the regex `keyPattern`, split on `;` (Dolphin `ISOPath\d+`, DuckStation and PCSX2 `[GameList] RecursivePaths` and `Paths`, Eden and Azahar `[UI] Paths\\gamedirs\\\d+\\path`, PPSSPP `[General] CurrentDirectory`). `xml-list`: the text of every `element` (Cemu's `GamePaths/Entry`). Values that are document tree links become paths the way `SaveRootSource.read` does.
  - `EmulatorDefinition.gameFolders: List<GameFolderSource> = emptyList()` and `EmulatorDefinition.folderGames: List<String> = emptyList()` (relative marker paths: a folder holding one is one game).
  - `class EmulatorFolders(private val definitions: List<EmulatorDefinition>, private val access: SaveRootAccess) { suspend fun read(installed: Set<String>): Map<String, List<String>> }`: package to the folders its settings name, read through the save root (`file` is a `PathTemplate`, `{root}` allowed for the resolved save root).
  - `LibraryScanner.scan(folders, …)` also yields a `LocalGame` per folder that holds a marker from any definition's `folderGames`, with `path` the folder, `size` 0 and no hashes; sigil extracts from the marker file.
  - The library scan uses the player's folders plus `EmulatorFolders.read(watched)`, distinct.

- [ ] **Step 1: Write the failing tests**

`GameFolderSourceTest`: `readsDolphinIsoPaths` (`ISOPaths = 2`, `ISOPath0 = /storage/emulated/0/Games/GC`, `ISOPath1 = …` → two paths), `readsRecursivePathsSplitOnSemicolons`, `readsCemuGamePaths`, `documentTreeLinkBecomesAPath`, `missingSectionGivesNothing`.
`EmulatorFoldersTest`: `readsFoldersOfWatchedEmulatorsOnly`, `unreadableSettingsGiveNoFolders`.
`LibraryScannerTest`: `folderWithAMarkerIsOneGame` (`fixtures/library/vita/PCSE00001/sce_sys/param.sfo` → one `LocalGame` with the folder's path, no hashes), `filesInsideAFolderGameAreNotGamesThemselves`.
`DefinitionFixturesTest`: each of the six updated definitions reads the game folders from its fixture's settings file.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*GameFolderSourceTest' --tests '*EmulatorFoldersTest' --tests '*LibraryScannerTest' --tests '*DefinitionFixturesTest'`
Expected: FAIL.

- [ ] **Step 3: Implement.** Each definition's `sources` gets a line per setting read. Settings shows the emulator folders under the player's, read-only, headed `settings_folders_emulators`, one `settings_folders_from_emulator` row each (folder, emulator).

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(library): read game folders from the emulators' own settings`

---

### Task 3: Vita3K, aPS3e and ARMSX3

**Files:**

- Create: `defs/vita3k.json`, `defs/aps3e.json`, `defs/armsx3.json`, fixture folders `fixtures/emulators/vita3k/`, `aps3e/`, `armsx3/`
- Modify: `core/definitions/SaveRootSource.kt` (`SourceFormat.YAML_KEY`), `core/definitions/DefinitionLoader.kt` (the list)
- Test: `coreTest/definitions/DefinitionFixturesTest.kt`, `coreTest/definitions/SaveRootSourceTest.kt`

**Interfaces:**

- Consumes: `folderGames` and `gameFolders` (Task 2).
- Produces:
  - `SourceFormat.YAML_KEY` (`yaml-key`): the value of a top-level `key: value` line (Vita3K's `config.yml` `pref-path`).
  - `vita3k`: packages `org.vita3k.emulator`, `org.vita3kplus.emulator`; layout `vita3k`; platform `psvita`; save root `{android_data}/files/vita`, or `pref-path` from `{android_data}/files/config.yml`; `folderGames: ["sce_sys/param.sfo"]`; `gameFolders`: `{root}/ux0/app`; profile from `config.yml` `user-id` (default `00`). Sources: Vita3K+ `AppStorage.kt` (`getExternalFilesDir(null)` plus `vita`), sigil `psvita.md` (layout row, default user `00`).
  - `aps3e`: package `aenu.aps3e`; layout `aps3e`; platform `ps3`; save root `{android_data}/files/aps3e/config`; `folderGames: ["PS3_GAME/PARAM.SFO", "PARAM.SFO"]`; `gameFolders`: `{root}/dev_hdd0/game`. Sources: aPS3e `Application.java` (`getExternalFilesDir("aps3e")`), sigil `ps3.md` (user `00000001`).
  - `armsx3`: packages `com.armsx3`, `com.armsx3.play`; layout `armsx3`; platform `ps3`; save root `{android_data}/files/config`; the rest as `aps3e`. Source: sigil `ps3.md` ("`files/config/` or the folder the user picked"); the picked folder is checked on the Thor in Task 11.
  - Extensions: `psvita`: `vpk`; `ps3`: `iso`, `pkg`.

- [ ] **Step 1: Write the failing tests**

`DefinitionFixturesTest`: `vita3kFindsItsSaveRootAndPrefPath`, `vita3kListsInstalledApps`, `aps3eFindsDevHdd0Games`, `armsx3UsesItsConfigFolder`; each fixture has one synthetic save under sigil's documented path and the test checks `EmulatorSync`'s plan finds it.
`SaveRootSourceTest`: `readsAYamlKey`, `yamlKeyInAnotherSectionIsIgnored` (an indented `pref-path:` doesn't count).

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*DefinitionFixturesTest' --tests '*SaveRootSourceTest'`
Expected: FAIL.

- [ ] **Step 3: Implement** the format and the three definitions, with `sources`; `docs/emulators.md` gets their rows.

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(emulators): add Vita3K, aPS3e and ARMSX3`

---

### Task 4: Cemu, XenDroid and Peanuts

**Files:**

- Create: `defs/cemu.json`, `defs/xendroid.json`, `defs/peanuts.json`, fixture folders
- Modify: `core/definitions/DefinitionLoader.kt`
- Test: `coreTest/definitions/DefinitionFixturesTest.kt`

**Interfaces:**

- `cemu`: package `info.cemu.cemu`; layout `cemu`; platform `wiiu`; save root `{android_data}/files`; `gameFolders`: `settings.xml` `GamePaths/Entry`; extensions `wua`, `wux`, `wud`, `rpx`. Sources: Cemu `ContextExtensions.kt` (`getExternalFilesDir(null)`, else `filesDir`), sigil `wiiu.md`.
- `xendroid`: packages `xendroid.compose`, `xendroid.compose.fork`; layout `xendroid`; platform `xbox360`; save root `{android_data}/files/compose`; extensions `iso`, `xex`, `zar`. Sources: XenDroid `Application.java` (`getExternalFilesDir("compose")`), sigil `xbox360.md`.
- `peanuts`: package `dev.nxnative.android.peanuts`; layout `peanuts`; platform `switch`; save root `{app_data}/files`, then `{android_data}/files`; extensions `nsp`, `xci`, `nsz`, `xcz`. Source: sigil `switch.md` ("in the app's files folder"); which of the two is checked on the Thor in Task 11.

- [ ] **Step 1: Write the failing tests**

`DefinitionFixturesTest`: `cemuFindsMlcSaves`, `cemuReadsGamePathsFromSettings`, `xendroidFindsContentSaves`, `peanutsFindsSavesInItsFilesFolder`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*DefinitionFixturesTest'`
Expected: FAIL.

- [ ] **Step 3: Implement** the three definitions with `sources`; `docs/emulators.md` rows.

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(emulators): add Cemu, XenDroid and Peanuts`

---

### Task 5: RetroArch

**Files:**

- Create: `defs/retroarch.json`, `core/retroarch/RetroArchConfig.kt`, `core/retroarch/RetroArchHistory.kt`, fixture `fixtures/emulators/retroarch/`
- Modify: `core/definitions/EmulatorDefinition.kt` (`perCore`), `core/sync/EmulatorSync.kt` (layout per game, the skip), `core/sync/SkipReason.kt`, `app/ui/emulators/EmulatorsScreen.kt`
- Test: `coreTest/retroarch/RetroArchConfigTest.kt`, `coreTest/retroarch/RetroArchHistoryTest.kt`, `coreTest/sync/EmulatorSyncTest.kt`

**Interfaces:**

- Produces:
  - `data class RetroArchConfig(val saveDir: String?, val stateDir: String?, val sortSavesByCore: Boolean, val sortSavesByContent: Boolean, val savesInContentDir: Boolean, val cloudSync: CloudSync?) { companion object { fun parse(text: String, root: String): RetroArchConfig } }`; `data class CloudSync(val url: String, val saves: Boolean, val states: Boolean)`, present only when `cloud_sync_enable = "true"` and `cloud_sync_driver = "webdav"`. Keys: `savefile_directory`, `savestate_directory`, `sort_savefiles_enable`, `sort_savefiles_by_content_enable`, `savefiles_in_content_dir`, `cloud_sync_enable`, `cloud_sync_driver`, `webdav_url`, `cloud_sync_sync_saves`, `cloud_sync_sync_configs`; a `:` prefix or `default` means relative to `root`.
  - `fun CloudSync.coversRomm(serverUrl: String): Boolean`: `url` starts with `serverUrl` (trailing slashes ignored) plus `/api/sync/retroarch/`.
  - `object RetroArchHistory { fun cores(lpl: String): Map<String, String> }`: content path to core library name (`core_path` file name without `_libretro_android.so` / `_libretro.so`) from `content_history.lpl` and every playlist under `playlists/`.
  - `EmulatorDefinition.perCore: Boolean = false`; with it, a game's layout is its core from the history, and a game with no core in the history is skipped with the note `games_no_core`.
  - `SkipReason.SYNCS_ITSELF` when cloud sync covers both saves and states for this RomM; when it covers one, only the other kind syncs.
  - `retroarch` definition: packages `com.retroarch.aarch64`, `com.retroarch`, `com.retroarch.ra32`; save root and config `{android_data}/files/retroarch.cfg`, else `{app_data}/files/retroarch.cfg` (RetroArch `UserPreferences.getDefaultConfigPath`). Platforms and extensions: those sigil has libretro rows for (`gb`, `gbc`, `gba`, `nes`, `snes`, `n64`, `nds`, `genesis`, `segacd`, `psx`, `psp`, `saturn`, `pce`, `ngp`, `wonderswan`, `lynx`).

- [ ] **Step 1: Write the failing tests**

`RetroArchConfigTest`: `readsSaveAndStateFolders`, `defaultMeansTheRoot`, `cloudSyncNeedsWebdav`, `coversRommOnlyForThisServersSyncPath`.
`RetroArchHistoryTest`: `mapsContentToItsCore`, `playlistEntriesCount`, `laterEntryWins`.
`EmulatorSyncTest`: `retroArchSyncingWithThisRommIsSkipped` (`SkipReason.SYNCS_ITSELF`), `syncToAnotherServerIsIgnored`, `statesStillSyncWhenRetroArchCoversSaves`, `gameUsesItsCoresLayout` (the upload's emulator is `snes9x`), `gameWithoutACoreIsNoted`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*RetroArchConfigTest' --tests '*RetroArchHistoryTest' --tests '*EmulatorSyncTest'`
Expected: FAIL.

- [ ] **Step 3: Implement.** The Emulators screen shows `emulators_syncs_itself` with the covered kinds for a skipped RetroArch.

- [ ] **Step 4: Run them to see them pass** (same command). Expected: PASS.

- [ ] **Step 5: Commit** `feat(emulators): add RetroArch and leave it alone when it syncs with RomM`

---

### Task 6: Versions and restore

**Files:**

- Modify: `core/romm/RommSaveSync.kt`, `core/sync/PullRunner.kt`, `app/ui/AppScreens.kt`, `app/ui/games/GamesScreen.kt`
- Create: `core/sync/Versions.kt`, `app/ui/versions/VersionsScreen.kt`, `app/ui/versions/VersionsViewModel.kt`
- Test: `coreTest/sync/VersionsTest.kt`, `coreIt/romm/RommIntegrationTest.kt`, `appDevice/ui/VersionsScreenDeviceTest.kt`

**Interfaces:**

- Consumes: `PullRunner`'s safety copy and sigil restore (Phase 2).
- Produces:
  - `RommSaveSync.versions(romId: Int, slot: String): List<RommSave>`: `GET /api/saves?rom_id=…&slot=…`, newest first.
  - `class Versions(private val source: RommSaveSync, private val pulls: PullRunner, private val running: suspend (String) -> Boolean) { suspend fun list(target: GameTarget, slot: String): List<RommSave>; suspend fun restore(target: GameTarget, version: RommSave, pkg: String): RestoreOutcome }`.
  - `sealed interface RestoreOutcome { data object Restored; data object EmulatorRunning; data class Failed(val message: String) }`.
  - `PullRunner.restoreVersion(...)`: as `pullSave`, with `overwriteLocal = true`, and without storing sigil's state or the record's hash, so the next sync uploads the restored save.

- [ ] **Step 1: Write the failing tests**

`VersionsTest`: `listsTheSlotsVersionsNewestFirst`, `restoreKeepsASafetyCopyFirst`, `restoredSaveUploadsOnTheNextSync` (the next `TwoWaySync` run uploads), `restoreRefusedWhileTheEmulatorRuns`, `failedRestorePutsTheSafetyCopyBack`.
`RommIntegrationTest`: `listsEveryVersionInASlot` (three uploads to one slot, `keep = null` → three).
`VersionsScreenDeviceTest`: `restoreAsksFirstAndShowsTheResult`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*VersionsTest'`
Expected: FAIL.

- [ ] **Step 3: Implement.** After a restore the app enqueues the emulator's sync. The Games screen's focused game gets a `games_versions` action (Y).

- [ ] **Step 4: Run them to see them pass**

Run: `./gradlew :core:test --tests '*VersionsTest'`, then `scripts/check-android.sh integration`, then `TEST_CLASS=…VersionsScreenDeviceTest` on the emulator.
Expected: PASS.

- [ ] **Step 5: Commit** `feat(versions): list a game's versions in RomM and restore one`

---

### Task 7: Pulling into shared memory cards

**Files:**

- Modify: `core/romm/RommSaveSync.kt`, `core/sync/PullRunner.kt`, `core/sync/SaveRestorer.kt`, `app/sigil/SigilSaveCollector.kt` (the unit's card path)
- Test: `coreTest/sync/PullRunnerTest.kt`, `coreIt/romm/RommIntegrationTest.kt`, `appDevice/sigil/SigilAdapterDeviceTest.kt`

**Interfaces:**

- Produces:
  - `RommSaveSync.mergeIntoCard(saveId: Int, core: String, cardPath: String, card: File, into: File)`: `POST /api/saves/{id}/content` with `core`, `container_path` (relative to the save root) and the card as `file`; the body is the merged card.
  - `SaveRestorer.cardOf(request): String?`: the card a unit's saves sit on, from sigil's located unit (a member with an `entry` names the card in `path`), else null.
  - In `PullRunner`, a save whose unit is on a card is pulled by merge: safety copy of the card, read the card, merge in RomM, write the merged card through the save root, collect to store sigil's state. Any failure leaves the card or puts the safety copy back, and notes `pull_failed` on the game.

- [ ] **Step 1: Write the failing tests**

`PullRunnerTest`: `saveOnACardIsMergedNotRestored`, `failedMergeLeavesTheCardAlone`, `failedCardWritePutsTheSafetyCopyBack`.
`RommIntegrationTest`: `mergesASaveIntoACard` (a synthetic DuckStation card with one game, merge a second game's save, the result lists both).
`SigilAdapterDeviceTest`: `sharedCardUnitNamesItsCard`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*PullRunnerTest'`
Expected: FAIL.

- [ ] **Step 3: Implement.**

- [ ] **Step 4: Run them to see them pass** (core tests, integration, the sigil device test). Expected: PASS.

- [ ] **Step 5: Commit** `feat(sync): pull saves into shared memory cards through RomM's merge`

---

### Task 8: Uploading games RomM doesn't have

**Files:**

- Modify: `core/settings/Settings.kt`, `core/romm/RommClient.kt`, `core/signin/` (scopes), `app/ui/settings/SettingsScreen.kt`, `app/ui/settings/SettingsViewModel.kt`, `app/work/SyncGraph.kt`
- Create: `core/upload/GameUploader.kt`, `core/upload/UploadRecords.kt`, `app/work/UploadGamesWorker.kt`
- Test: `coreTest/upload/GameUploaderTest.kt`, `coreIt/romm/RommIntegrationTest.kt`, `coreTest/signin/SignInScopesTest.kt`

**Interfaces:**

- Produces:
  - `Settings.uploadGames: Boolean = false`; `Settings.scopes: Set<String>` (what the last sign-in got).
  - `SignIn.scopes(uploadGames: Boolean): List<String>`: Phase 1's list, plus `roms.write` and `tasks.run` when true.
  - `RommClient.uploadGame(platformId: Int, file: File, romId: Int? = null, chunkBytes: Int = 8 * 1024 * 1024, progress: (Long) -> Unit)`: `POST /api/roms/upload/start` (headers `x-upload-platform`, `x-upload-filename`, `x-upload-total-size`, `x-upload-total-chunks`; JSON body `{"filename": …, "rom_id": …}`; answer `{"upload_id": …}`), then each chunk as `PUT /api/roms/upload/{upload_id}` with `x-chunk-index` and the raw bytes (every chunk `ceil(size / chunks)` bytes, the last one the rest), then `POST …/{upload_id}/complete`; on any failure `POST …/{upload_id}/cancel`. An empty file takes no chunks. `RommClient.scan(platformIds: List<Int>)`: `POST /api/tasks/scan` with `{"type": "quick", "platforms": [...]}`; 403 or 409 are not errors. The integration test confirms the route prefix.
  - `class GameUploader(…) { suspend fun run(games: List<LocalGame>): UploadSummary }`: each `NotInRomm` game whose platform RomM has, not answered "not in RomM", not uploaded before (`UploadRecords` by path, size and mtime); multi-file games send the referenced files after the first, with `rom_id` once a scan has made the ROM, otherwise as separate files in the platform folder. After the uploads, a scan of those platforms, then a catalog refresh.
  - `UploadGamesWorker` runs after the library refresh when `uploadGames` is on, on unmetered networks only.

- [ ] **Step 1: Write the failing tests**

`GameUploaderTest`: `uploadsOnlyGamesRommLacks`, `skipsPlatformsRommDoesNotHave` (notes `upload_no_platform`), `interruptedUploadCancelsTheSession`, `uploadedGameIsNotSentTwice`, `scanRefusedStillCountsTheUpload` (403 on scan → `upload_waiting_for_scan`).
`SignInScopesTest`: `uploadingGamesAsksForWriteAndScan`.
`RommIntegrationTest`: `uploadsAGameInChunksAndScansIt` (a 3-chunk synthetic `.gb` file, scan, the catalog then has it).

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*GameUploaderTest' --tests '*SignInScopesTest'`
Expected: FAIL.

- [ ] **Step 3: Implement.** Turning the setting on starts the sign-in with the wider scopes (`settings_upload_games_signin`); the setting turns on when it succeeds. Status shows `upload_progress` while a game uploads.

- [ ] **Step 4: Run them to see them pass** (core tests, then integration). Expected: PASS.

- [ ] **Step 5: Commit** `feat(upload): upload games RomM doesn't have when the player asks`

---

### Task 9: The "Run script as Root" starter

**Files:**

- Create: `core/start/StartFile.kt`, `app/start/ScriptStarter.kt`
- Modify: `app/start/HelperLauncher.kt` (`StartResult.NeedsPlayer`), `app/work/SyncGraph.kt` (starters), `core/helper/HelperMessages.kt` (`SetBootLine`), `core/helper/HelperRequestHandler.kt`, `app/helper/HelperServer.kt`, `app/ui/setup/` (the starter step), `app/start/BootReceiver.kt`
- Test: `coreTest/start/StartFileTest.kt`, `coreTest/helper/HelperRequestHandlerTest.kt`, `appDevice/start/ScriptStarterDeviceTest.kt`

**Interfaces:**

- Produces:
  - `object StartFile { const val FOLDER = "Download/SaveHalla"; const val NAME = "start-savehalla.sh"; fun text(command: String): String }`: one line, the command, then `\n`; under 256 characters (`StartCommand.MAX_LENGTH`).
  - `ScriptStarter(id = "script")`: `available()` is true; `start(command)` writes the start file when its text differs and returns `StartResult.NeedsPlayer(path)`. It is last in `starters()`.
  - `LaunchResult.NeedsPlayer(path)`: setup shows `setup_script_steps` with the path and waits for the helper to connect, as for the other starters.
  - `SetBootLine(id, enabled: Boolean)`: the helper adds or removes exactly `StartCommand.build(…, "script", …)` in `/data/boot_start.sh` when the file exists, and answers `NOT_FOUND` when it doesn't. Sent when "Start at boot" changes with the script starter in use.
  - After a boot without the helper and with the script starter, the attention notification is `helper_start_script`.

- [ ] **Step 1: Write the failing tests**

`StartFileTest`: `isOneLineUnder256Characters`, `runsTheSameCommandAsTheOtherStarters`.
`HelperRequestHandlerTest`: `bootLineIsAddedOnce`, `bootLineIsRemoved`, `otherBootLinesStay`, `noBootScriptIsNotFound`.
`ScriptStarterDeviceTest`: `writesTheStartFileAndWaitsForThePlayer`, `rewritesAStartFileSomeoneChanged`.

- [ ] **Step 2: Run them to see them fail**

Run: `./gradlew :core:test --tests '*StartFileTest' --tests '*HelperRequestHandlerTest'`
Expected: FAIL.

- [ ] **Step 3: Implement.** On the emulator, the device test runs the start file's line itself with `su` to stand in for the firmware menu.

- [ ] **Step 4: Run them to see them pass** (core tests, then the device test). Expected: PASS.

- [ ] **Step 5: Commit** `feat(start): start the helper from the firmware's Run script as Root menu`

---

### Task 10: The Thor's bottom screen

**Files:**

- Create: `app/ui/bottom/BottomScreen.kt` (`Presentation` with a `ComposeView`), `app/ui/bottom/BottomScreenController.kt`
- Modify: `app/MainActivity.kt`, `app/ui/status/StatusScreen.kt`, `app/ui/status/FocusPanel.kt`
- Test: `appDevice/ui/BottomScreenDeviceTest.kt`, `appTest/ui/StatusLayoutTest.kt`

**Interfaces:**

- Produces: `class BottomScreenController(activity: ComponentActivity, focused: StateFlow<FocusUi?>)`: shows a `Presentation` on the first display of `DisplayManager.DISPLAY_CATEGORY_PRESENTATION` while the activity is started, with the focused game's two slots large (`SlotMeter` at its large size) and the face-button legend; dismisses it on stop and when the display goes. `StatusScreen(… , panelElsewhere: Boolean)` drops the right-hand column when true.

- [ ] **Step 1: Write the failing tests**

`BottomScreenDeviceTest` (the emulator gets a second display with `settings put global overlay_display_devices 1080x1240/320`): `focusedGameShowsOnTheSecondDisplay`, `statusDropsItsColumnWhileTheSecondDisplayShowsIt`, `removingTheDisplayBringsTheColumnBack`.
`StatusLayoutTest`: `oneScreenKeepsTheColumn`.

- [ ] **Step 2: Run them to see them fail** (`TEST_CLASS=…BottomScreenDeviceTest`). Expected: FAIL.

- [ ] **Step 3: Implement.**

- [ ] **Step 4: Run them to see them pass.** Expected: PASS.

- [ ] **Step 5: Commit** `feat(ui): show the focused game on the Thor's bottom screen`

---

### Task 11: End to end, the Thor check, and the docs

**Files:**

- Modify: `appDevice/e2e/EndToEndDeviceTest.kt`, `README.md`, `docs/how-it-works.md`, `docs/emulators.md`, `docs/superpowers/specs/2026-12-22-savehalla-design.md` (a "Phase 3 notes" line for each Decision that changed a designer's call)

- [ ] **Step 1: Write the failing end-to-end test** `restoringAnOlderVersionSendsItToRomm`: two uploads from the stand-in, restore the first from the Versions screen, close: RomM's newest save in the slot has the first one's content.
- [ ] **Step 2: Run it to see it fail, then fix what it shows** (`TEST_CLASS=…EndToEndDeviceTest`).
- [ ] **Step 3: Docs.** How it works: versions, cards, game uploads, title matching, emulator folders, the script starter, the bottom screen, RetroArch's own sync. Emulators: the new rows. README: status says all three phases are in.
- [ ] **Step 4: All checks.** `scripts/check-android.sh all`, `device` (test server up), `integration`, `scripts/check-base.sh all`, `scripts/check-shell.sh all`. Expected: all pass, Kover at or above 80, changed lines at or above 90%.
- [ ] **Step 5: The Thor check (needs the player's go-ahead).** With a release build: packages installed for each new definition, their save roots (ARMSX3's picked folder, Peanuts' files folder), RetroArch's config, the bottom screen's display (presentation category). Fix definitions from what the Thor shows, with a `sources` line saying so.
- [ ] **Step 6: Commit** `docs: describe phase 3` and the fixes as their own commits.

---

## Copy

New strings, after Impeccable's clarify pass and the full humanizer pass. Glossary as before, plus: "version" is one of RomM's kept copies of a save; "restore" puts a version back on the device.

```xml
<!-- Games: matching and versions -->
<string name="games_matched_by_title">Matched by name</string>
<string name="games_versions">Versions</string>
<string name="games_no_core">SaveHalla doesn\'t know which core plays this game yet. Play it once in RetroArch and its saves sync after that.</string>

<!-- Versions -->
<string name="versions_title">Versions of %1$s</string>
<string name="versions_row">%1$s · %2$s</string>
<string name="versions_empty">RomM has no saves of this game yet.</string>
<string name="versions_restore">Restore</string>
<string name="versions_confirm_title">Restore the save from %1$s?</string>
<string name="versions_confirm_body">SaveHalla keeps your current save as a safety copy for 30 days, then sends this version to RomM as the newest save.</string>
<string name="versions_running">SaveHalla can\'t restore a save while %1$s is running. Close it, then try again.</string>
<string name="versions_restored">Save restored. SaveHalla is sending it to RomM.</string>
<string name="versions_failed">Couldn\'t restore this version, so the save on this device is unchanged. %1$s</string>

<!-- Settings: folders and uploads -->
<string name="settings_folders_emulators">Also read from emulator settings</string>
<string name="settings_folders_from_emulator">%1$s · %2$s</string>
<string name="settings_upload_games">Upload games RomM doesn\'t have</string>
<string name="settings_upload_games_detail">Sends the game file to RomM so its saves can sync. Uploads run on Wi-Fi only.</string>
<string name="settings_upload_games_signin">Uploading games needs more permission in RomM. Sign in again and approve it.</string>
<string name="upload_progress">Uploading %1$s to RomM</string>
<string name="upload_waiting_for_scan">%1$s is uploaded. RomM adds it at its next library scan, and its saves sync after that.</string>
<string name="upload_no_platform">%2$s can\'t be uploaded because RomM has no %1$s platform. SaveHalla tries again once you add the platform in RomM.</string>

<!-- Emulators: RetroArch -->
<string name="emulators_syncs_itself">RetroArch syncs with RomM itself</string>
<string name="emulators_syncs_itself_saves">Its cloud sync sends saves to your RomM server, so SaveHalla only syncs save states.</string>
<string name="emulators_syncs_itself_states">Its cloud sync sends save states to your RomM server, so SaveHalla only syncs saves.</string>
<string name="emulators_syncs_itself_both">Its cloud sync sends saves and save states to your RomM server, so SaveHalla leaves RetroArch alone.</string>

<!-- Setup and notification: script starter -->
<string name="starter_script">Run script as Root</string>
<string name="setup_script_steps">Open your handheld\'s settings, choose Run script as Root, and pick %1$s. SaveHalla continues once the helper starts.</string>
<string name="helper_start_script">The helper isn\'t running, so closed games aren\'t uploaded. To start it, choose Run script as Root in your handheld\'s settings and pick %1$s.</string>
```
