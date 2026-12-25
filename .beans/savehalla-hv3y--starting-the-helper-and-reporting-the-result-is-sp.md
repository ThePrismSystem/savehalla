---
# savehalla-hv3y
title: Starting the helper and reporting the result is spread over six call sites
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:58Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B9).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B9: Starting the helper and reporting the result is spread over six call sites

- `graph.launcher(scope).ensureRunning(graph.settings.read().starter)` appears at:
  - `app/work/SyncEmulatorWorker.kt:66`
  - `app/work/StartHelperWorker.kt:32`
  - `app/work/WakeReceiver.kt:46`
  - `app/service/SyncStatusService.kt:79`
  - `app/ui/versions/VersionsViewModel.kt:151`
  - `SetupViewModel.kt:111`, with an explicit starter
- `HELPER_START_SCRIPT` notification is posted in both `SyncEmulatorWorker.kt:68-74` and `StartHelperWorker.kt:47-49`. `helperRunning` is set in `SyncEmulatorWorker.kt:67` and `SyncStatusService.kt:81,89`, but not by `StartHelperWorker`.
- **Change:**
  - Let `HelperLauncher.ensureRunning` default its `preferred` from a settings supplier.
  - Add one top-level `suspend fun SyncGraph.startHelper(scope): LaunchResult` (in a new file, because `SyncGraph` is at 10 functions). It sets `helperRunning` and posts HELPER_STOPPED or HELPER_START_SCRIPT.
- **Do together with:** silent-failures I11 (StartHelperWorker never clears `helperRunning`). Done this way, the fix lives in one place instead of a third copy.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

work/HelperStart.kt: SyncGraph.ensureHelper (the player's starter) and startHelper (also sets helperRunning and posts the notice). Both workers use startHelper; the wake receiver, status service and Versions use ensureHelper. HelperLauncher keeps its constructor, which is at detekt's parameter limit.
