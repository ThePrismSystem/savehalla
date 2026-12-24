---
# savehalla-axuw
title: The Status headline ignores sync errors
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T15:07:05Z
parent: savehalla-xcni
blocked_by:
    - savehalla-3a2m
---

A failing game doesn't change the headline, can fall out of the 20 rows shown, and only RomM's answers send a notification.

PR 1: Stop silent data problems. Found by: Silent failure review (silent-failures C3).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review C3: Failing games don't change the headline, can fall out of the list, and most failures never notify

- `core/status/StatusModel.kt:64-72`, `core/status/StatusRows.kt:106-110,144`, `app/work/SyncEmulatorWorker.kt:149-157`
- Scenario: a game's collect keeps being refused by sigil (NEEDS_KEY, DAMAGED, KEYS_INCOMPATIBLE, IO, UNCOLLECTED twice), or its state file can't be read (`BackupRunner.kt:158`), or a pull fails. Each case only sets `lastError`. `StatusModel.summary` ignores `lastError`, so the headline and the ongoing notification say "Every save is in RomM." The FAILED row sorts by `atMs` = the last successful upload, which is null for a game that never succeeded. `take(20)` then drops it once more than 20 games have records. A notification goes out only when `lastError` starts with "RomM answered ", so sigil, IO and pull errors never notify. With 20+ games, a game whose backups have never worked can be invisible everywhere.
- Fix: add a `failing` count to `StatusInput`/`Summary` (shown below SignedOut and HelperStopped, above AllInRomm). Always list FAILED rows (as `needs` does, or sort them first). Notify on any newly set `lastError`, not only RomM's answers.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

StatusInput.failing counts games with a lastError plus emulators with a recorded error (StatusModel.failing), and Summary.Failing shows below SignedOut, HelperStopped and NeedsAnswer. FAILED rows are always in the recent list. Any newly set lastError sends the UPLOAD_FAILED notification, and a stopped run sends SYNC_FAILED. Tests: StatusModelTest.failingGamesChangeTheHeadline, StatusModelTest.failingCountsGamesAndEmulators, StatusRowsTest.failedRowsAreAlwaysListed.
