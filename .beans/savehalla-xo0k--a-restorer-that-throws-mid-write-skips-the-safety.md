---
# savehalla-xo0k
title: A restorer that throws mid-write skips the safety copy put-back
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T15:13:28Z
parent: savehalla-xcni
---

The Xbox restorer lets IOException escape mid-replace, so the safety copy is never put back and the drive is left half replaced. Catch it, put the copy back and report the failure. The typed refusal code (types 4) makes the rule that only an IO refusal may have written files explicit.

PR 1: Stop silent data problems. Found by: App code review, Core code review, Silent failure review, Test coverage review, Type design review (code-core 10, code-app I7, silent-failures C6, tests I1, types 4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review 10: A restorer that throws mid-restore skips the put-back

`core/sync/PullRunner.kt:222` (and the `Refused IO` branch at `:242-245`)

The safety copy is put back only for `RestoreResult.Refused(IO)`. `XboxFolderRestorer` (app) lets `IOException`/`HelperGone` from `access.write` propagate, and any sigil exception that isn't a `SigilException` propagates too. The pull then exits through `TwoWaySync` with a half-written save folder and no put-back. The next run sees a local change, and if the player picks "keep device", the mixed save goes up as the newest.
Fix: wrap `restorer.restore` in try/catch for `IOException` (and `RuntimeException`), attempt `putBack(kept)`, and return `failed(...)`. If the helper is gone, keep a "pending put-back" note so the next run restores the copy first.

### App code review I7: `XboxFolderRestorer` lets `IOException` escape mid-replace, which bypasses the safety-copy put-back

- **Where:** `P/xbox/XboxFolderRestorer.kt:37-54` (writes at `:48`, removes at `:51`).
- **What goes wrong:** `PullRunner.restore` puts the safety copy back only for `RestoreResult.Refused("IO")`. If an `access.write` or `access.remove` fails partway (a helper `Failure`, or `HelperGone`), the exception escapes. hakuX's drive is left with some files from RomM and some old ones. The safety copy sits in `files/safety`, which no screen exposes. On the next run, `changedHere` is true and the game becomes a conflict. Choosing "keep this device" then uploads the mixed save to RomM as the newest. In the worker, any exception other than `HelperGone` also fails the work permanently (`Result.failure`); in the launch path it causes I5.
- **Fix:** Wrap `replace` (and the `XboxDrive.entries` read in `restore`) in `catch (e: IOException) { RestoreResult.Refused(RestoreResult.IO, e.message) }`, so `PullRunner` restores the safety copy. `HelperGone` can be rethrown after that if the run should be retried.

### Silent failure review C6: `XboxFolderRestorer` lets write errors escape, so put-back never runs

- `app/xbox/XboxFolderRestorer.kt:29-31` (only `XboxSaveUnit.read` is inside the try), `:48,51` (`access.write` / `access.remove` throw `IOException`)
- Scenario: a hakuX pull writes some of a game's files, then the helper answers a part with a Failure (no space, BAD_REQUEST "A part … is missing") or goes away. The IOException leaves `restore()` instead of returning `Refused(IO)`. `PullRunner.restore` never reaches its put-back. The exception then either fails the whole worker (C1) or, as HelperGone, becomes a Retry. The drive is left with a mixed set of files, the record isn't updated, and later runs see a "local change" (CONFLICT; see C5 for where that leads).
- Fix: wrap `replace()` in `try { … } catch (e: IOException) { RestoreResult.Refused(RestoreResult.IO, e.message) }`, so `PullRunner` puts the safety copy back.

### Test coverage review I1: No test covers a restorer that throws, as opposed to returning `Refused(IO)`.

- Code: `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/PullRunner.kt:222` has no try around `restorer.restore`. `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/xbox/XboxFolderRestorer.kt:48` writes file by file, and `RootFileAccess.write` throws `IOException` or `HelperGone` on failure.
- The bug it lets through: a hakuX pull that fails partway leaves the Xbox save folder half replaced, with some new files, some old and stale files not removed. The safety copy is never put back. The run ends as Retry (helper gone) or as a crashed worker. The next run sees a local change and offers that broken mix as a conflict or upload.
- Existing tests: `PullRunnerTest.FakeRestorer` never throws, and `XboxFoldersTest` has no failing write.
- Test to add: a `PullRunnerTest` case where the restorer writes one file and then throws `IOException`. Expect the original file back from the safety copy and `PullOutcome.Failed`. Also an `XboxFoldersTest` case where the second `write` throws.

### Type design review 4: `RestoreResult.Refused.code` is a string, and the rule "only IO may have written files" lives in a magic value

- **Where:**
  - `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/SaveRestorer.kt:30-38` (`code: String`, `IO = "IO"`)
  - `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/PullRunner.kt:243`
  - `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/xbox/XboxFolderRestorer.kt:37-55`
- **Risk:** The only restorer that isn't sigil has no way to express "partly written". `XboxFolderRestorer.replace` calls `access.write` once per file, and `RootFileAccess.write` throws `IOException` when the helper refuses a part. That exception leaves `restore()` raw, so:
  - `PullRunner.restore` never gets `Refused("IO")` and never calls `putBack(kept)`, leaving a half-replaced Xbox save on the device;
  - the exception escapes `pullSave` → `TwoWayPulls` → `EmulatorSync.withRoot`, which only catches `HelperGone`, and fails the worker.
  `CollectResult.Refused.code` has the same stringly-typed contract: `BackupRunner.kt:367-368` compares against `"AMBIGUOUS"`/`"UNCOLLECTED"` literals that must match `SigilCodes` in another module.
- **Change:**
  - Add explicit outcomes: `RestoreResult.PartlyWritten(problem)` and `Refused(kind: RefusalKind, problem)`, with a core `enum RefusalKind { AMBIGUOUS, UNCOLLECTED, DAMAGED, OTHER(...) }` mapped once in `SigilCodes`.
  - Have `XboxFolderRestorer` catch `IOException` around the writes and return `PartlyWritten`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

PullRunner treats a restorer that throws an IOException like a Refused(IO): the safety copy goes back. XboxFolderRestorer catches write and remove errors and returns Refused(IO) itself. Tests: PullRunnerTest.restorerThatThrowsGetsItsCopyPutBack, XboxFoldersTest.writeErrorRefusesWithIo.
