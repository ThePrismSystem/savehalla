---
# savehalla-n76n
title: A launch or version restore can overlap a sync of the same emulator
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:14:14Z
parent: savehalla-03b8
---

No test covers it. Write the tests the reviewer describes and fix what they find.

PR 3: Two-way sync and the launch check. Found by: Test coverage review (tests I7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review I7: No test covers a launch or version restore while a sync of the same emulator is running.

- Code: `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/TwoWayPulls.kt:27` checks `running()` once before all pulls. `LaunchGuard` and `VersionsViewModel` pull independently of `SyncEmulatorWorker`.
- `PullRunner.kt:219` reads `sigilState` and line 234 writes it, while `BackupRunner.kt:236` and `:290` read and write the same key. Each update is atomic on its own, but a read-then-write across a restore can overwrite the newer base.
- The bug it lets through: the emulator is relaunched during the close sync's pulls, or a launch pull and the worker restore the same save root at once. The result is interleaved writes and a stale sigil state, so the next run sees false changes or conflicts.
- Tests to add: a `TwoWaySyncTest` case where `running` flips to true after the first pull, so the remaining pulls must be deferred. A test where `BackupRunner` and `PullRunner` touch the same layout key in turn must keep the restore's state.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

TwoWayPulls asks whether the emulator runs before each pull (save or state); once it does, that game and the rest are deferred. BackupRunner only writes its sigil state when the stored one is still the base it collected against, so a restore in between keeps its newer state. Tests: TwoWaySyncTest.emulatorStartedDuringPullsDefersTheRest, backupAfterARestoreKeepsTheRestoresState.
