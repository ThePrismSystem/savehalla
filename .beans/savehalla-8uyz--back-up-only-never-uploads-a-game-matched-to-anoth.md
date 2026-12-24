---
# savehalla-8uyz
title: Back up only never uploads a game matched to another ROM
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:16:34Z
parent: savehalla-03b8
---

sigil reports the save unchanged, and only two-way forces the upload.

PR 3: Two-way sync and the launch check. Found by: Test coverage review (tests I2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review I2: In backup-only mode, a game re-matched to another ROM is never uploaded.

- Code: `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/backup/BackupRunner.kt:207`, which uploads only when `result.changed || path in plan.force`. `plan.force` is set only in `TwoWaySync.kt:169`.
- `BackupPlannerTest.gameMatchedToAnotherRomIsCollected` shows the planner wants the game collected. Sigil's state is per platform/layout and is never reset, so sigil reports the save unchanged (`SigilAdapterDeviceTest.secondCollectWithStateIsUnchanged`). `keep()` (line 240) then writes a fresh record for the new ROM without uploading.
- The bug it lets through: changing a "Which game" answer, a RomM re-import that changes IDs, or a server switch leaves the save absent from the new ROM until it changes again.
- Test to add: an `EmulatorSyncTest` case in backup-only mode. Upload to rom 7, re-answer to rom 8, sync with the collector reporting unchanged. Expect exactly one upload to rom 8.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

BackupPlanner forces the upload of a collected game whose record names another ROM (BackupPlan.force), since sigil's per-platform state reports it unchanged. Tests: EmulatorSyncTest.rematchedGameUploadsInBackupOnly (red, then green) and rematchedGameUploadsInTwoWay (two-way already uploaded it; kept as coverage).
