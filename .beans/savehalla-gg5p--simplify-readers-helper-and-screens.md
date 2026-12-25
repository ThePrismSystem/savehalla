---
# savehalla-gg5p
title: Simplify readers, helper and screens
status: completed
type: task
priority: normal
tags:
    - pr-8
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-25T22:49:22Z
parent: savehalla-v9ew
---

One INI scanner, one /proc scan and one tick flow.

PR 8: Docs, types and simplification. Found by: Simplification review (simplify:3, simplify:4, simplify:5, simplify:9, simplify:10, simplify:11, simplify:12).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Simplification review 3

3. **One INI scanner in place of three.** C/definitions/IniFile.kt:5-23, GameFolderSource.kt:44-61, SaveRootSource.kt:91-108. Add `IniFile.entries(text)` giving (section, key, value). Keep each caller's rule: last wins for `parse`, first wins for SaveRootSource, every repeat for GameFolderSource. Also keep "no section" (null in two, "" in one) and `parse`'s empty sections. Comment lines are skipped only by `parse` today; no shipped key or pattern can match one, so skipping them everywhere is safe. ~30 lines fewer.

### Simplification review 4

4. **HelperProbe ships in the release app but is only for the device test.** A/helper/HelperProbe.kt and proguard-rules.pro:8-10. Its only caller is scripts/device-test.sh:17, which runs the debug APK. Move it to android/app/src/debug/kotlin and drop the keep rule. Safe: `src/debug` compiles into the same module, so `internal` still works. Verify with the device job. ~60 lines moved.

### Simplification review 5

5. **Unused parts of the collector and restorer interfaces.**
   - `SaveCollector.profiles` (C/backup/SaveCollector.kt:33): implemented in LayoutRouting.kt:28, SigilSaveCollector.kt:94 and XboxFolderCollector.kt:40, never called outside tests.
   - `Collected.identityHash` and `Collected.size` (SaveCollector.kt:71-80): read only by its own `equals` and SigilAdapterDeviceTest. XboxSaveUnit.identityHash is then used only by its test.
   - `RestoreResult.Restored.contentHash` (C/sync/SaveRestorer.kt:22): never read; PullRunner.kt:228-245 uses the hash from RomM. Decide on tests T5 first, since checking a restore could use it.
   - ~50 lines plus test edits. Best done with R5.

### Simplification review 9

9. **ProcSnapshot walks /proc twice per watch.** C/watch/ProcSnapshot.kt:14-39, called together at A/helper/EventFollower.kt:43-44. One scan of process ID to full name, with `read` and `mains` derived from it. The two results then agree; today a process can start between the scans. ~15 lines.

### Simplification review 10

10. **PathPolicy repeats "this folder or below" three times.** C/helper/PathPolicy.kt:44, 48, 62. One private `File.isWithin(folder)`. Worth it since it is the helper's security check. ~5 lines.

### Simplification review 11

11. **Five copies of the UI's tick flow.** SettingsViewModel.kt:43, StatusViewModel.kt:47, EmulatorsViewModel.kt:32, GamesViewModel.kt:28, SetupViewModel.kt:42. One `ticks(everyMs)`; StatusViewModel maps it to the time. ~10 lines.

### Simplification review 12

12. **Small ones, 1-5 lines each.**
    - Redundant catches: SerializationException extends IllegalArgumentException, as C/romm/RommHttp.kt:93 notes. Drop the first catch at RommHttp.kt:102, C/store/JsonFileStore.kt:56 and C/retroarch/RetroArchHistory.kt:25.
    - C/sync/EmulatorSync.kt:674 repeats `FolderWalk.MAX_DEPTH`.
    - C/xbox/XboxSaveUnit.kt:98 repeats `FileHasher.hex`.
    - A/service/SyncStatusService.kt:146 builds `Watch` by hand; `Settings.watchRequest` exists (C/settings/Settings.kt:117). It sends a pair read earlier, so keep it reading the same settings.
    - `DeviceCode.verificationPath` (C/romm/RommModels.kt:14) is never read. Its DTO field is required, so dropping that too would accept answers now refused.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

IniFile.entries is the one INI scanner. HelperProbe is in the debug build only. The collector's profiles, identity hash and size and the restorer's hash, which nothing read, are gone. A watch reads /proc once. The screens share one tick flow. The status service sends Settings.watchRequest. The folder check in PathPolicy was already one function.
