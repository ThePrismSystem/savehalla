# More emulators Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Support the 27 emulators of `savehalla-b3sj` and the nightly versions, on shared parts, and fix three bugs, for 0.1.0-alpha.14.

**Architecture:** Definitions stay JSON in `core`. Families, one `Setting` reader, one path template and `Place` replace the special cases, and give the same `Redirects` and `EmulatorRun` as now. Sigil keeps reading the formats. `FolderUnit` packs what sigil does not know.

**Tech Stack:** Kotlin, kotlinx.serialization, Jetpack Compose, libsu, argosy-sigil 2.0.0.

**Spec:** `docs/superpowers/specs/2027-01-01-more-emulators-design.md`

## Global Constraints

- Facts from an emulator's source, never its code. Each fact is in the definition's `sources`.
- No save is written to a folder that the emulator does not use. A selected folder on a card that is out stops the sync.
- hakuX's unit stays the same, byte for byte.
- Sigil stays 2.0.0, unmodified.
- Patch coverage is 90%, and both sides of each branch have a test.
- Each PR has a line under `## [Unreleased]` in `CHANGELOG.md`, or the `skip-changelog` label.
- Text is ASD-STE100.
- One Gradle build at a time, with `nice` and `timeout`.
- Each PR gets one fresh review before the merge.

## Review Focus

1. A definition moves to the new fields and its save root changes without an error. Each existing definition resolves to the same roots, redirects and options (Task 2.1).
2. An INI file has a key two times. Each source takes the value that it took before (Task 2.3).
3. A path fits two games. It gives none (Task 2.4).
4. A card with a selected folder is out. The run stops for places with a game variable too (Task 2.5).
5. The emulator that sent a copy is turned off before it uploads. The other one uploads the save (Task 1.3).

---

`C` is `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core`, `T` is the same path under `src/test`, and `U` is `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/ui`.

Unit tests run with `cd android && nice timeout 600 ./gradlew :core:test --tests '<class>'`. A test that must fail is run first, and each task ends with a signed commit.

## PR 1: the three bugs (`fix/alpha14-bugs`)

### Task 1.1: Light status bar icons (w5jm)

**Files:** Modify `android/app/src/main/kotlin/.../MainActivity.kt:51`. Test: `android/app/src/androidTest/.../ui/SystemBarsDeviceTest.kt` (create).

- [ ] Test `iconsAreLightInALightSystemTheme`: launch `MainActivity` and assert that `WindowCompat.getInsetsController(window, decorView)` has `isAppearanceLightStatusBars == false` and `isAppearanceLightNavigationBars == false`. Run it with `cmd uimode night no`.
- [ ] Call `enableEdgeToEdge(SystemBarStyle.dark(TRANSPARENT), SystemBarStyle.dark(TRANSPARENT))`.

### Task 1.2: The A button's label (j76s)

**Files:** Modify `U/status/{ListLines,GamePanel,GameList,StatusScreen}.kt`, `U/bottom/BottomScreen.kt`, `U/status/PanelState.kt`, `strings.xml`. Test: `StatusScreenDeviceTest.kt`.

**Interfaces:** Produces `enum class LineAction { OPEN, CLOSE }`, `ListLines.action: LineAction?` (null on a game or without focus), and `PanelState.line: LineAction?`, which the Status screen sets and both legends read.

- [ ] Tests: `aHeadingNamesWhatADoes` (focus on a closed console gives "Open", A then gives "Close"), `aTouchedHeadingHasTheFocus`, `theBottomScreenNamesIt`.
- [ ] `overviewLegend` takes `line`. With a line, it shows only A with `legend_open` ("Open") or `legend_close` ("Close"), and X when a question waits.
- [ ] A touch on a heading requests its focus before the toggle.

### Task 1.3: A copied save goes up once (g28h)

**Files:** Create `C/backup/CopiedSaves.kt`. Modify `C/share/SaveSharer.kt`, `C/share/ShareSide.kt`, `C/sync/TwoWayPlanner.kt`, `C/sync/EmulatorSync.kt`, `C/sync/LostSaves.kt`, `C/launch/LaunchCheck.kt`. Test: `T/sync/SharedSavesSyncTest.kt`, `T/share/SaveSharerTest.kt`, `SameSavesEndToEndDeviceTest.kt`.

**Interfaces:** Produces `GameRecord.copyOf: CopyOf?` with `data class CopyOf(pkg, hash, before, here, sinceMs, isOverdue)`, `GameRecord?.waitsForSource(changed: Boolean): Boolean`, and `SyncRecords.withCopiesSettled(pkg, settings, now): SyncRecords`, which each sync and launch check applies first. `syncedWith` clears `copyOf`.

- [ ] `SaveSharer.noteCopied` notes a copy that RomM lacks, with the files as they are. While they stay so, the save takes no part in the sync.
- [ ] `withCopiesSettled`: the source sent the copy, so both are synced. The source synced another save, so the copy never goes up. The source is off, or one hour passed since the first sync that waited, so this emulator sends it. `BackupRunner` looks at the source one more time before that upload.
- [ ] `sourceOf`: a copy of a copy that waits names the first source.
- [ ] Tests: `aCopyIsLeftToItsSource`, `aCopyOlderThanWhatItsSourceSentNeverGoesUp`, `aCopyInTwoWaySyncWaitsAndThenTakesTheNewerSave`, `anotherDevicesSaveDoesNotReplaceACopyThatWaits`, `aSaveMadeAfterTheCopyGoesUp`, `anOverdueCopyStaysBehindASourceThatSendsFirst`, `aCopyOfACopyWaitsForTheFirstSource`, `aCopyGoesUpWhenItsSourceWillNotSendIt`.
- [ ] In `aCloseGivesTheSaveToTheOtherEmulator`, save again without a wait between the closes, and count RomM's saves at the end.

## PR 2: the shared parts (`refactor/definition-parts`)

### Task 2.1: Hold what the definitions do now

**Files:** Create `T/definitions/ResolvedDefinitionsTest.kt` and `src/test/resources/resolved/<package>.json`.

**Interfaces:** Produces `resolved(definition, pkg, access): Resolved` in the test sources: save root, redirects, options, profile, game folders, states and names.

- [ ] Write the files from the code on `main`, over the folders in `fixtures/`. The test compares each package with its file. No later task of this PR changes a file, except for a change that the spec asks for.

### Task 2.2: Families

**Files:** Modify `C/definitions/DefinitionLoader.kt`. Create `resources/emulators/families/*.json`. Test: `T/definitions/DefinitionLoaderTest.kt`.

**Interfaces:** Produces `internal fun withFamily(own: JsonObject, family: (String) -> JsonObject): JsonObject`.

- [ ] Tests: `aFieldReplacesThatOfTheFamily`, `sourcesAreAddedTogether`, `aFamilyIsThereAndHasNoFamilyItself`, `everyFileIsListed`.
- [ ] Move Peanuts Native, Banana Native, Asterwake, aPS3e, ARMSX3, NetherSX2 and ARMSX2 to families. Another family comes with its second definition.

### Task 2.3: `Setting`

**Files:** Create `C/definitions/Setting.kt`. Modify `SaveRootSource.kt`, `GameFolderSource.kt`, `EmulatorDefinition.kt` and all definitions. Test: `T/definitions/SettingTest.kt`, which takes over the format cases of `SaveRootSourceTest` and `GameFolderSourceTest`.

**Interfaces:** Produces `data class Setting(file, format, key?, section?, keyPattern?, element?, onlyIf?)` with `fun value(text: String): String?` and `fun values(text: String): List<String>`. `SaveRootSource(setting, subfolder?, folder?, ownFolder?)` keeps what a path means.

- [ ] Test `aRepeatedKeyTakesTheLastOne`, and one case for each format.
- [ ] Remove `OptionFormat`, `GameFolderSource` and the parsers in `SaveRootSource`.

PR 2 ends here, with Task 2.6. Tasks 2.4, 2.5 and 2.7 are a pull request of their own, `refactor/definition-places`.

### Task 2.4: Paths with a game's parts

**Files:** Modify `C/definitions/PathTemplate.kt`. Create `C/definitions/GamePath.kt`. Test: `T/definitions/GamePathTest.kt`.

**Interfaces:** Produces `class GamePath(template: String)` with `val fixed: String`, `fun of(parts: Map<GamePart, String>): String?`, `fun match(path: String): Map<GamePart, String>?`, and `enum class GamePart { TITLE_ID, SAVE_ID, HIGH, LOW, SERIAL, STEM, PROFILE }`.

- [ ] Tests: `aPathGivesItsGame`, `aGameGivesItsPath`, `aRepeatedPartMustAgree`, `aPartStaysInItsFolder`, `aPathForTwoGamesGivesNone`.

### Task 2.5: Places

**Files:** Create `C/definitions/Place.kt`. Modify `C/definitions/SaveFolders.kt` and `C/sync/Redirects.kt`. Test: `T/sync/PlacesTest.kt`, `T/sync/RedirectedRootAccessTest.kt`.

**Interfaces:** Consumes `Setting`, `GamePath`. Produces `data class Place(at, from, path?, relativeTo?, onlyIfThere, depth?)` and `fun List<Place>.ofGame(titleId, resolve)`. `redirectsFor` finds the saves that exist, and `EmulatorRun.redirectsFor` gives a game without a save its place. A second, older path comes with the first emulator that needs it.

- [ ] Tests: `aPlaceShowsASaveWhereSigilLooks`, `aGameWithoutASaveHasAPlace`, `aPlaceIsEitherFixedOrTheGames`.
- [ ] Remove `MovedFolder`, `SecondaryRoot` and `SaveFolders.global`. `PerGameFolders` stays, because its keys name the games. Keep the order of `redirectsFor`. `EdenSaves`, `keptInApp`, `DolphinCards` and `DolphinNands` stay.

### Task 2.6: One file per emulator, one place per fact

**Files:** Modify the definitions, `catalog.json`, `docs/emulators.md`, `EmulatorCatalogTest`. `CLAUDE.md` is local only.

- [ ] Merge PPSSPP with PPSSPP Duo. Split `pcsx2.json` into `nethersx2.json` and `armsx2.json` on the family `pcsx2`.
- [ ] Turn `EmulatorCatalogTest` around: no package is in the catalog and in a definition.
- [ ] Remove the source lists from `docs/emulators.md` and link to the definitions.

### Task 2.7: 3comp as the proof

- [ ] Do the recipe below for 3comp, without a family, as no other emulator has its folders. Its save and extra data, each with its format file, are places in the layout `azahar`.

## The recipe for an emulator

Each emulator below is one task with these steps:

- [ ] Read the facts again in the source at the commit that the spec used, and note the commit in `sources`.
- [ ] Add `fixtures/<name>/`, with a case in `DefinitionFixturesTest` for the default folders and for each setting that moves a save.
- [ ] Add an `EmulatorSyncTest` case: a save goes up, comes down, and lands in the same file with the same bytes.
- [ ] Write the definition, and add it to the loader, the README table and `docs/emulators.md`.
- [ ] If its format has a family in `SaveFamilies`, add a `SaveFamiliesDeviceTest` case for both directions.

## PR 3: relatives (`feat/emulator-relatives`)

- [x] **Labels.** `EmulatorDefinition.labels: Map<String, String>` and `List<EmulatorDefinition>.installed(label: (String) -> String?)`. Tests: the right label, a wrong one, no label, and two definitions for one package.
- [x] **States.** An app without a name in `stateMakers` has its package as the name, so its states are its own. Apps that can load each other's states have the same name there. States that are in RomM keep their names.
- [x] **Slots.** `uploadSlot(deviceId, pkg)` always names the package. Remove `hasTwin`.
- [x] **DataStore.** `C/definitions/PreferencesDataStore.kt`: `fun read(text: String): Map<String, List<String>>`, for strings, booleans, whole numbers and string sets. The file goes through as text with a character for each byte. Tests use bytes that the official protobuf library wrote with the schema of DataStore, and damaged files.
- [x] Emulators: Citron Neo, Lemon, Citra MMJ, Fractal (and `mlc_path` for Cemu), melonDS, NetherSX2-Turnip, EmuCoreX, RPCSX, Xbox-Mali, X360 Mobile, Alpine, Valhall Native.
- [x] Nightly versions: `dev.eden.eden_nightly`, `org.ppsspp.ppsspplegacy`, RetroArch's `.quest` build, and those in the other emulators' build files.

## PR 4: saves named after the game's file (`feat/file-saves`)

- [x] **`FileSaves`** replaces `MelonSaves`, and `MelonPlanner` becomes `FileSavePlanner`. The layout gives the ending. Tests: each location, a profile's subfolder, and a folder that cannot be written.
- [x] **States by file name.** `IdForm.CONTENT_NAME`.
- [x] Emulators: SeedlessDS, Joey64 (waits while its two copies differ), Lemuroid (an unknown core is not synced), Flycast, Gopher64 (SHA-256 kept in the library index, header name as `n64_goodname`).

## PR 5: apps that run games without an emulator (`feat/native-apps`)

- [x] Pocket Native, ctrnative (`sm3dl` is the base folder itself), WiiDS's Mario Kart Wii, New Super Mario Bros. Wii and Super Smash Bros. Brawl.
- [x] `docs/emulators.md` names the mods that WiiDS keeps apart. A note in the app would need a look through each mod's folder at each sync.

Vita Native goes to PR 6. Its slot files have other names than those of Vita3K, so its saves need their own tag.

## PR 6: SaveHalla's packer (`feat/folder-unit`)

- [x] **Hold hakuX's bytes.** The tests of the packer on `main` run against the new one, with the same hashes.
- [x] **`FolderUnit`** replaces `XboxSaveUnit`, `XboxFolderCollector` and `XboxFolderRestorer`. It follows `request.redirects`. Test `aRedirectedFileIsPackedAndPutBack`.
- [x] **Files of a game.** `EmulatorDefinition.packed` has the paths. Each emulator has its own layout name, which is its name in RomM, so no `tag` is necessary.
- [x] The platform names are `pico` and `scummvm`.
- [x] Emulators: Vita Native, Play!, PICO-8, ScummVM.

## PR 7: X1 BOX (`feat/x1-box`)

- [x] Measure first: read and write one save in an 8 GB sparse image through the helper. If sigil or the helper copies the full image, stop this PR and ask the user.
- [x] The save folder is the one with `hdd.img`. A safety copy is the save of one game. The sync waits while `.x1box-sync` is there.

## PR 8: PokeDaisy (`feat/pokedaisy`)

- [x] WiiDS's Galaxy, Sunshine and four more games. `EmulatorDefinition.parts` has a place and a layout for each.
- [x] `EmulatorSync` takes redirects and groups in one run. Test `aGameWithAPlaceOfItsOwnSyncsBesideTheOthers`.
- [x] The save folders in PokeDaisy's order: one game's folder, the saves folder, the "also look in" folders. A DS game looks beside the game first.

## PR 9: how to add a fork (`docs/add-an-emulator`)

- [ ] `CONTRIBUTING.md`: the checklist from the spec, and an example of a fork with one file.

## Release

- [ ] Ask the user before the Thor test, and before the tag and the `release` approval.
- [ ] On the Thor: back up first, then test each app that runs there. Confirm X360 Mobile, NetherSX2-Turnip and Xbox-Mali. Write "not tested on a device" in the docs for the others.
