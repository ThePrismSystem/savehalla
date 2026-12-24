---
# savehalla-3a2m
title: Sync errors end the sync job without a retry, a record or a notification
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T15:07:05Z
parent: savehalla-xcni
---

Any exception other than HelperGone fails the worker silently, and the Status screen keeps saying every save is in RomM. Record the cause per emulator, notify, retry IO-type causes, and catch per-game IO errors so one bad file doesn't stop the emulator.

PR 1: Stop silent data problems. Found by: Silent failure review, Test coverage review (silent-failures C1, tests I3, silent-failures M1, tests S5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review C1: Any exception other than `HelperGone` ends the sync worker as FAILURE, and nothing records or reports it

- `app/work/SyncEmulatorWorker.kt:77-83` (try/finally with no catch), `core/sync/EmulatorSync.kt:251-275` (catches only `HelperGone`)
- Exceptions that can reach it:
  - `app/helper/HelperRootAccess.kt:42-43`: a walk Failure other than NOT_FOUND (REJECTED_PATH, for example a save or state folder that is a symlink outside the allowed folders, or IO).
  - `app/helper/HelperRootAccess.kt:82` via `core/backup/BackupPlanner.kt:112`: a state file that goes away between the snapshot and the hash gives NOT_FOUND, which throws.
  - `core/sync/EmulatorFolders.kt:170`: `access.copy` of an installed game's marker.
  - `core/library/LibraryScanner.kt:54` from `core/match/Matcher.kt` (`byIdOrLateHash`): `FileHasher.hash` on a large, not-yet-hashed ROM that was deleted, or that sits on an SD card that has been removed since the daily scan.
  - `core/library/LibraryScanner.kt:132,143`: `readLines()` on an unreadable .m3u or .cue during `refresh()`.
  - `app/xbox/XboxFolderRestorer.kt:48,51` (see C6).
  - `JsonFileStore.write` failing with ENOSPC.
- Scenario: CoroutineWorker turns the throw into `Result.failure()`. There is no retry, no `lastError`, and no notification. FAILED work isn't counted as "waiting" (`app/work/SyncGraph.kt:169`), so the Status screen and the ongoing notification keep saying "Every save is in RomM." When the cause doesn't go away (a REJECTED_PATH folder, a missing ROM until the next daily rescan), every close and every 6-hourly check fails the same silent way.
- Fix: in `SyncEmulatorWorker.withHelper`, catch `IOException` and `RuntimeException` (rethrow `CancellationException`). Record the cause per emulator in a store the Status screen reads ("<Emulator>: backup failed: …"), post an attention notification, and return `Result.retry()` for IO-type causes. In `EmulatorSync`, also catch per-game IO errors (the state hash, the marker copy, a game's hashing) and record them on that game, so one bad file doesn't stop the whole emulator.

### Test coverage review I3: A plain `IOException` during a sync run escapes and the worker is not retried.

- Code: `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/EmulatorSync.kt:272` catches only `HelperGone`. `HelperRootAccess.walk/sha256/remove` throw a plain `IOException` for helper Failures: IO, REJECTED_PATH, or NOT_FOUND when a state file vanished between the walk and its hash.
- In `SyncEmulatorWorker` (`android/app/src/main/kotlin/io/github/theprismsystem/savehalla/work/SyncEmulatorWorker.kt:77-84`), the exception escapes `doWork`. WorkManager records failure rather than retry, the waiting list is not updated, and the close waits for the 6-hour periodic check.
- The test fixture only ever throws `HelperGone` (`android/core/src/test/kotlin/io/github/theprismsystem/savehalla/core/sync/EmulatorSyncFixture.kt:220`).
- Test to add: `EmulatorSyncTest` cases where `walk` throws `IOException("IO")` and where `sha256` throws for a changed state. Expect `SyncResult.Ran(Retry)` or a recorded error, never a thrown exception.

### Silent failure review M1: Silent failure review

`app/work/SyncEmulatorWorker.kt:80`: when the session is gone after a completed run, `report()` is skipped. The retry's `before` already contains that run's conflicts and refusals, so their CONFLICT and UPLOAD_FAILED notifications are never sent.

### Test coverage review S5: Test coverage review

`SyncEmulatorWorker.report` and `attend` (`android/app/src/main/kotlin/io/github/theprismsystem/savehalla/work/SyncEmulatorWorker.kt:110-157`) are only reached on the E2E happy path. That leaves untested: Retry to retry, SignedOut to `markSignedOut`, a new RomM refusal to a notification, and helper not running (`:68`) to success, which drops the close. Extract the mapping and unit-test it.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The worker catches what a run throws and sorts it with runFailureOf: storage errors and RomM being unreachable or answering 5xx retry, anything else stops until the next close or check. The cause is kept per emulator in SyncRecords.emulatorErrors, a notification goes out when the message is new (withEmulatorError), and a run that finishes clears it. report() now runs even when the helper went away, so the retry doesn't swallow that run's notifications (M1). A state file whose hash fails is noted on its game (BackupPlan.unreadable) and the other games go on; a later state upload clears that note. The worker glue itself gets its device test with savehalla-g96x (S5). Tests: RunFailureTest.ioRetriesAndOtherErrorsStop, SyncRecordsTest.sameFailureNotifiesOnce, EmulatorSyncTest.oneUnreadableStateFailsOnlyItsGame, EmulatorSyncTest.aStateThatReadsAgainClearsItsError.
