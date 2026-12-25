---
# savehalla-92xe
title: Simplify the sync code
status: completed
type: task
priority: normal
tags:
    - pr-8
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-25T22:49:21Z
parent: savehalla-v9ew
---

Smaller functions and no paired lists.

PR 8: Docs, types and simplification. Found by: Simplification review (simplify:1, simplify:2, simplify:6, simplify:7, simplify:8).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Simplification review 1

1. **TwoWayPulls: lists passed as pairs.** C/sync/TwoWayPulls.kt:44-123 passes `failed to deferred`, then `pulled to failed`, through three functions. Put the three lists in one private class for the run, with `pullGame` and `noted` as its methods. Safe: same order and same lists, all private. ~40 lines. If R1 is done, do it with R1. In the same spirit, `refreshed(…, now: Pair<…>)` at C/sync/TwoWaySync.kt:237-245 can take the snapshot and the plan by name.

### Simplification review 2

2. **EmulatorSync.runOf does five reads in 59 lines.** C/sync/EmulatorSync.kt:214-272. Split into `optionsOf`, `gameSettingsOf` and `ownCardsOf`. Move `snapshot`, the two note functions and CardReads out of the 674-line file. Safe: private code moves only. ~150 lines moved.

### Simplification review 6

6. **The opening of a helper session is repeated.** `routedAccess` + `SaveTools.collector` + `emulatorSync` + `pullRunner` are built by hand in A/launch/LaunchGuard.kt:75-91, A/ui/versions/VersionsViewModel.kt:155-161 and A/work/SyncEmulatorWorker.kt:123-142. Add one small class in SyncGraph built from client, session and package. R3's lock would then have one home. ~40 lines.

### Simplification review 7

7. **"When the save last changed here" is computed three ways.** C/sync/TwoWaySync.kt:126-129, A/launch/LaunchGuard.kt:133-149, A/ui/status/StatusViewModel.kt:152. Add `BackupPlan.changedAt(path)` for the first two. LaunchCheck could then set `hereMs` itself and `changedHere` goes. ~20 lines.

### Simplification review 8

8. **LaunchGuard rebuilds a PullPass to add `proceed`.** A/launch/LaunchGuard.kt:99-102. Give `EmulatorRun.pullPass` (C/sync/PullRunner.kt:63) a `proceed` parameter. ~5 lines; part of R3 if that is done.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The card reads, notes and snapshot moved out of EmulatorSync.kt into files of their own, and runOf had already moved to RunSettings.kt. EmulatorTools builds what the worker, the launch check and the Versions screen each built by hand. changedAtMs says in one place when a save last changed. The paired lists in TwoWayPulls and the rebuilt PullPass had already gone.
