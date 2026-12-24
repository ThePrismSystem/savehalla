# SaveHalla: more emulators Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Sync the saves of Peanuts Native, Asterwake and Banana Native wherever the player put them, and add PPSSPP Duo, WatermelonDS and hakuX.

**Architecture:** A definition can redirect parts of its save root (`saveFolders`): SaveHalla reads the emulator's global and per-game save folders and presents them to sigil as the layout's `saves/<id>` folders, through a path-rewriting `SaveRootAccess` and `SigilFileAccess`. WatermelonDS reuses the RetroArch core-group path (games grouped by save folder, saves found by file name) with a planner of its own. hakuX gets a SaveHalla-built unit in sigil's Xbox format, because sigil 2.0.0 reads Xbox saves only from a disk image.

**Tech Stack:** Kotlin 2.4, kotlinx.serialization, argosy-sigil 2.0.0 (unmodified), the root helper.

**Spec:** docs/superpowers/specs/2026-12-22-savehalla-design.md

## Global Constraints

- Sigil stays unmodified; no GPL code (facts from emulator sources only, cited in each definition's `sources`).
- Detekt: under 11 functions per class, ReturnCount 2, line length 120. Kover 80; Codecov patch 90%.
- TDD: each behavior has a test that failed first. UI text goes through the clarify and humanizer passes.
- Ask before merging each PR.

## Review Focus

- A per-game save folder equal to the global folder means the global folder (`<folder>/<title ID>`), as the player confirmed.
- Two games pointing at one per-game folder (Banana Native on the Thor): each game's unit is that whole folder; the conflict check stops a pull from overwriting the other game's newer files.
- A picked folder that is gone: the game's saves read as absent, nothing is written there until it exists again.
- A WatermelonDS game whose folder SaveHalla can't reach (a tree URI with no path) is skipped, not synced into the wrong folder.
- hakuX restore keeps file times, since an Xbox game lists its saves by them.

---

### Task 1: Redirects (core)

**Files:** Create `core/.../sync/Redirects.kt`, `core/.../sync/RedirectedRootAccess.kt`; tests `RedirectsTest`, `RedirectedRootAccessTest`.

**Interfaces:**

- Produces `data class Redirects(val folders: Map<String, String>)` (relative prefix below the root to a real folder); `fun real(root: String, relative: String): String` (longest matching prefix wins, else `"$root/$relative"`); `fun under(relative: String): List<String>` (deeper prefixes below a walked folder).
- Produces `class RedirectedRootAccess(inner: SaveRootAccess, root: String, redirects: Redirects) : SaveRootAccess`; `walk("$root/saves", d)` merges the redirected folders in, and leaves out what a deeper redirect replaces.

- [ ] Tests: `saves` → global and `saves/<id>` → picked: reads, writes and removes land in the real folders; walking `saves` lists `<id>/...` from the picked folder and the rest from the global one; a path outside every redirect is untouched.
- [ ] Implement; run `:core:test`; commit `feat(core): redirect parts of a save root to other folders`.

### Task 2: Save folders from the emulator's settings

**Files:** Create `core/.../definitions/SaveFolders.kt` (+ test); modify `EmulatorDefinition.kt` (`saveFolders: SaveFolders? = null`), `EmulatorSync.kt`, `EmulatorRun`/`CollectRequest` (`redirects: Map<String, String> = emptyMap()`), app `SigilSaveCollector`/`SigilSaveRestorer` (wrap access in `RedirectedFileAccess`), `LaunchGuard`/`VersionsViewModel` callers if they build access.

**Interfaces:**

- `@Serializable data class SaveFolders(val global: SaveRootSource? = null, val perGame: PerGameFolders? = null)`, `PerGameFolders(file: String, keyPrefix: String)` (prefs XML strings named `<prefix><title id>`).
- `fun SaveFolders.redirects(global: String?, perGame: Map<String, String>): Redirects`: `saves` → global when set; `saves/<id>` → picked and `saves/<id>_device` → `<picked>_device` when the picked folder isn't the global one.

- [ ] Tests: the redirect rule above (global only, per-game only, both, per-game equal to global, trailing slash); EmulatorSync test: a Peanuts-like definition with a global folder outside the root uploads the save found there.
- [ ] Device test (SigilLayoutsDeviceTest): sigil collects and restores a `peanuts` unit through `RedirectedFileAccess`.
- [ ] Commit `feat: read per-game and global save folders from the emulator`.

### Task 3: Peanuts, Asterwake, Banana Native, PPSSPP Duo definitions

- [ ] `peanuts.json` gains `saveFolders` (global: `{app_data}/shared_prefs/peanuts.xml` `save_dir`; perGame: `{app_data}/shared_prefs/launcher.xml` `folder_save_`); new `asterwake.json` (`dev.asterwake.android`, platforms `switch-2`, `switch`) and `banana-native.json` (`dev.bananative.android`, `switch-2`), per-game folders only, extensions `nup`, `nsp`. New `ppsspp-duo.json` (`org.ppsspp.ppssppduo`, as PPSSPP).
- [ ] DefinitionFixturesTest cases for each; DocumentTree test for a `content://…/tree/<id>/document/<id>` memory stick path.
- [ ] docs/emulators.md sections. Commit `feat: add Asterwake, Banana Native and PPSSPP Duo`.

### Task 4: WatermelonDS

**Files:** Create `core/.../melonds/MelonPlanner.kt` (+ test); generalize `EmulatorSync.CoreRun` to take a `CorePlan` from either planner; `EmulatorDefinition.stemSaves: StemSaves? = null`; `watermelonds.json`.

- Settings: `{app_data}/shared_prefs/me.magnum.melondualds_preferences.xml`: `use_rom_dir` (default true) puts saves beside each game; else `sram_dir` (first of a string set, a tree URI through `DocumentTree.toPath`). `save_file_use_srm_extension` true → layout `libretro`, else `melonds`. States `<stem>.ml<slot>` in the save folder when `save_state_location` is `SAVE_DIR` (default) or `ROM_DIR`.
- [ ] Tests: beside-game groups per folder; `sram_dir` one group; `.srm` picks `libretro`; an unreachable tree URI skips the game.
- [ ] Commit `feat: add WatermelonDS`.

### Task 5: hakuX

**Files:** Create `core/.../xbox/XboxFolderUnit.kt` (+ test); helper `WriteFile.mtimeMs: Long? = null` applied by `HelperFileWriter`; app collector/restorer routing layout `hakux` to it; `hakux.json`; SigilLayouts test allows SaveHalla's own layouts.

- Drive: `{app_data}/files/native/hdd/Partition1` (E:), names matched without case. Unit: zip of `UDATA/<save id>/…` and `TDATA/<save id>/…` (id in lowercase hex), files only, each entry with the file's time; artifact `<save id>.zip`. Hash: MD5 of the sorted lines `<entry>:<md5>` joined with `\n` (sigil docs/save-units.md). Restore replaces both folders and sets each file's time.
- [ ] Tests: unit entries and hash against a fixed fixture; unchanged saves give the same hash; restore writes times and removes files the unit lacks; a local change since the last sync is a conflict.
- [ ] Commit `feat: add hakuX`.
