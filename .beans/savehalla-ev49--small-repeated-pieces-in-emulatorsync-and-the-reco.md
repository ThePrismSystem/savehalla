---
# savehalla-ev49
title: Small repeated pieces in EmulatorSync and the records
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify C1, simplify C3, simplify C4, simplify C5, simplify C12).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review C1: Simplification review

**Small repeated pieces in `EmulatorSync`:**
   - `entries.filterValues { !it.isDirectory }.keys.sorted()` appears at `core/sync/EmulatorSync.kt:178-182`, `:317-321` and `:404-408`, and at `core/backup/SaveLocator.kt:22-26`, with a variant at `:45`. Add `val files: List<String>` to `SaveSnapshot`.
   - The card-ID memo (`HashMap` plus lambda) is duplicated in `glance` (`:168-175`) and `backUp` (`:311-314`). Move it into `Scan`, which is a separate class and so doesn't count toward `EmulatorSync`'s function limit.

### Simplification review C3: Simplification review

**`saveRoots` is written twice for per-core emulators:** `backUp` writes each group's root (`EmulatorSync.kt:346`), and `CoreRun` then overwrites it with the emulator root (`:387`). For melonDS the intermediate value is a game folder. Record it once in `withRoot` after the root is found. Note that this also records it for `SYNCS_ITSELF`, which today records nothing; that is a small behaviour change to confirm. Related: silent-failures minor 14.

### Simplification review C4: Simplification review

**Recording a conflict:** `records.update { conflicts + (c.key to c) }` appears at `BackupRunner.kt:135`, `TwoWayPulls.kt:85` and `LaunchPrompt.kt:106`, and `withRemote(x.id, x.updatedAt, x.originDeviceId)` at `TwoWayStep.kt:24,27`, `TwoWaySync.kt:141` and `LaunchPrompt.kt:105`. Add `SyncRecords.withConflict(c)` and a `Conflict.withRemote(save: RommSave)` overload (a state overload too, or a shared interface).

### Simplification review C5: Simplification review

**Building `Watch` from settings:** `Watch(id, settings.watched.toList(), settings.holds)` is built at `StartHelperWorker.kt:35`, `SettingsViewModel.kt:131` and `SyncStatusService.kt:128`. Add `fun Settings.watchRequest(id)`. Do it with code-app I1, which changes what a Watch means for holds.

### Simplification review C12: Simplification review

**Branch check repeated:** `perCore || melonSaves != null` appears at `EmulatorSync.kt:161,260`. This is covered by types S4 (sealed save model), so no separate action here.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SaveSnapshot.files, SyncRecords.withConflict, Conflict.withRemote(save or state) and Settings.watchRequest(id) replace the repeated pieces. Writing saveRoots twice (C3) stays, since changing it changes behavior.
