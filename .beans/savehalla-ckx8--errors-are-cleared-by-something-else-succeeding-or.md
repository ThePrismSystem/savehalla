---
# savehalla-ckx8
title: Errors are cleared by something else succeeding, or never
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Keep save, state and pull errors apart, each cleared by its own success.

PR 3: Say what isn't backed up. Found by: Silent failure review, Type design review (types:T8, silent:M1, silent:M4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review T8: `lastError: String?` has no source, so errors stay after the problem is gone

- `C/backup/SyncRecords.kt:56`; `C/backup/BackupRunner.kt:387` (the source is guessed with `startsWith("Couldn't read ")`), `:284-296`
- A state upload RomM refuses (such as a 400 or 413) sets lastError to RomM's message. When that state later uploads, the error stays because it lacks the prefix. The game shows FAILED, and the summary says Failing, until a save upload or a pull clears it. `keep()` doesn't clear a collect error either, when the next collect works but finds nothing changed.
- Conversely, a save upload clears a state's error.
- Fix: `errors: Map<ErrorSource, String>` with SAVE, STATE and PULL, each cleared by its own success. Read the old field as SAVE.

### Silent failure review M1

- **M1. A sync skipped because the emulator is open clears its recorded error.** `app/work/SyncEmulatorWorker.kt:90-94`: `fallback` is null for any `Skipped`, so `emulatorErrors - pkg` runs without a run having succeeded. The headline can return to "Every save is in RomM." until the next close. Confirmed. Fix: clear only on `Ran` with outcome Done.

### Silent failure review M4

- **M4. A pulled state clears the save's error from the same run.** `core/sync/PullRunner.kt:280-283` sets `lastError = null`. If the save's upload was refused moments before, the row shows "downloaded" and no notification is sent. The next run records it again. Confirmed. Fix: clear only state errors, as `core/backup/BackupRunner.kt:387` does.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

GameRecord.errors keeps the save's, the pull's and each state's error apart, and only the same part syncing clears it. alpha.2's one error is read as the save's. The emulator's problem goes only when a run finishes (SyncResult.problemOf).
