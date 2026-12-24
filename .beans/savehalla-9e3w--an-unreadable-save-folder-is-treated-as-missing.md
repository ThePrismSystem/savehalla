---
# savehalla-9e3w
title: An unreadable save folder is treated as missing
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T15:25:20Z
parent: savehalla-xcni
---

With All files access revoked or an SD card removed, the emulator is skipped with no message, and a Stat failure lets a state be overwritten without a safety copy. Treat any failure except not-found as an error, and tell the player when a known save folder can't be read.

PR 1: Stop silent data problems. Found by: Silent failure review, Test coverage review (silent-failures C4, tests I4, silent-failures M14, silent-failures M16).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review C4: A missing save root, or one that can't be read, skips the emulator silently

- `core/sync/EmulatorSync.kt:252-254`, `app/work/SyncEmulatorWorker.kt:115`, `app/helper/HelperRootAccess.kt:31-32`, `core/sync/LocalRootAccess.kt:16`
- `HelperRootAccess.exists` treats every Stat Failure (REJECTED_PATH, IO) as "doesn't exist". `LocalRootAccess.exists` is `File.exists()`, which is false for shared storage once "All files access" has been revoked. Setup is the only place that checks `isExternalStorageManager()`.
- Scenario: the player revokes All-files access, or the SD card holding a RetroArch, PPSSPP or redirected root is unmounted. `saveRoot()` finds nothing, so the result is `Skipped(NO_SAVE_ROOT)` and then `Result.success()`, with no record, notification or status. `records.saveRoots[pkg]` keeps the old path, so the Emulators screen still shows a root. Backups for that emulator stop while the status says all is well. The same `exists()==false` also skips redirected folders (`core/sync/RedirectedRootAccess.kt:259`).
- Fix: make `exists` throw on any Failure except NOT_FOUND. Report `Skipped(NO_SAVE_ROOT)` for a watched emulator that had a root before as an attention item ("can't find <Emulator>'s saves"). Check `isExternalStorageManager()` in the status input and show it as a blocking summary.

### Test coverage review I4: `HelperRootAccess` has no tests, and it hides access errors as "missing".

- Code: `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/helper/HelperRootAccess.kt:31` (`exists`) and `:34` (`readText`) treat any non-Stat or non-Text answer (REJECTED_PATH, IO) as absent.
- The bug it lets through: a save root that the emulator's settings name but the helper refuses (an SD-card volume missing from `Volume.defaults`, or a package not in Hello) is skipped silently. The sync falls back to the default root, which may hold stale saves, or reports NO_SAVE_ROOT, and still reports success.
- It is `@DeviceOnly` and only used incidentally by the E2E test.
- Test to add: an `app/src/test` test using the existing `FakeHelper` (as `RootFileAccessTest` does). A rejected path must throw or report the refusal, not return false or null. Also cover `walk` NOT_FOUND versus IO.

### Silent failure review M14: Silent failure review

`core/sync/EmulatorSync.kt:346`: `saveRoots` is never cleared when a later run finds no root, so the Emulators screen shows a stale save root (part of C4).

### Silent failure review M16: Silent failure review

`core/sync/PullRunner.kt:268`: the state safety copy is gated on `exists()`, which (via `HelperRootAccess`) is false on any Stat Failure. A state can then be overwritten without a copy if Stat fails but Write succeeds.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

HelperRootAccess.exists, readText and walk throw on any helper Failure except NOT_FOUND (readText also returns null for an oversized file). LocalRootAccess asks java.nio whether a path exists and throws when it can tell neither way, as without All files access. A watched emulator whose save root is gone after a run that found one throws "Can't find <Emulator>'s saves...", which the worker records, notifies and retries (M14: saveRoots keeps the old path on purpose, as the place to look). The status input carries filesAccess and the headline shows Summary.NoFilesAccess with a button to the settings page. A state pull already fails without writing when exists throws (M16). Tests: HelperRootAccessTest.accessDeniedThrowsAndNotFoundIsMissing, LocalRootAccessTest.aFolderItCantLookIntoThrows, EmulatorSyncTest.removedCardBlocksPullsAndSaysSo, StatusModelTest.missingAllFilesAccessBlocks, PullRunnerTest.stateCopyIsKeptWhenStatFails (guard).
