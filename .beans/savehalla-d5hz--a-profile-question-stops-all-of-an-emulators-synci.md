---
# savehalla-d5hz
title: A profile question stops all of an emulator's syncing
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T15:27:46Z
parent: savehalla-xcni
---

Until the player picks a profile, no saves, states or pulls run for that emulator. Only the Emulators screen hints at it, and picking a profile doesn't start a sync.

PR 1: Stop silent data problems. Found by: Silent failure review (silent-failures C2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review C2: A profile question stops all of the emulator's backups and pulls, and nobody is told

- `core/backup/BackupRunner.kt:301` (AMBIGUOUS → `Step.Stop(NeedsProfile)`), `:176` (`saves() ?: states()` also skips every state), `core/sync/EmulatorSync.kt:342-347` (stores the choices only), `app/work/SyncEmulatorWorker.kt:126` (`else -> Result.success()`; `attend()` has no case for it), `core/status/StatusModel.kt:64-72` (the summary ignores it)
- Scenario: a Switch emulator (Eden, for example) with two user profiles, and either no `profileFrom` or one that failed to read (see I6). The first game sigil calls AMBIGUOUS stops the run. Nothing is uploaded or pulled for any game of that emulator, now or on any later run. The only hint is a profile picker on the Emulators screen. The headline says "Every save is in RomM." and no notification goes out. Picking a profile (`app/ui/emulators/EmulatorsViewModel.kt:73-79`) doesn't queue a sync either, so the backup waits for the next close or 6-hourly check.
- Fix: count `profileChoices` for watched packages with no chosen profile as a "needs answer" item in `StatusModel.needsAnswer` and the Status list, post an attention notification on `NeedsProfile`, and queue `SyncEmulatorWorker` when a profile is picked.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

StatusModel.needsAnswer counts watched packages with recorded profileChoices and no chosen profile. The worker sends a NEEDS_PROFILE notification the first time a package asks, and EmulatorsViewModel.profile queues SyncEmulatorWorker. The headline's needs-answer text says "questions" since a profile isn't a game. Test: StatusModelTest.unansweredProfileNeedsAnAnswer. A row in the Status list for the profile question (with Answer next opening Emulators) is not built.
