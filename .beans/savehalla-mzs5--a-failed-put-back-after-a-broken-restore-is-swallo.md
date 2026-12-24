---
# savehalla-mzs5
title: A failed put-back after a broken restore is swallowed
status: completed
type: bug
priority: critical
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T15:13:28Z
parent: savehalla-xcni
---

When putting the safety copy back fails, the error is dropped and a dead helper session is reused. Keep a pending put-back on the game's record, retry it first on the next run, and hold uploads and prompts for that game until it succeeds.

PR 1: Stop silent data problems. Found by: Silent failure review (silent-failures C5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review C5: A failed put-back after a broken restore is swallowed, and the only copy can't be reached

- `core/sync/PullRunner.kt:243,249-258`
- Scenario: sigil's restore of a multi-file save (a Switch, 3DS or PSP folder) fails partway. The usual cause is the helper going away mid-restore: sigil's file access throws HelperGone, which becomes Refused(IO). `putBack` then writes through the same dead `pass.access`, throws `HelperGone`, and is swallowed ("the copy stays in the safety folder"). The save on the device is now half old and half new. `lastError` says only "IO: …". On the next two-way run the half-written save counts as a local change, so the result is CONFLICT. If the player picks "keep this device", the broken save is uploaded as the newest. Nothing in the app lists or restores safety copies (they sit in `filesDir/safety`), and `prune()` deletes them after 30 days.
- Fix: when put-back fails, persist the pending safety-copy path on the game's record. At the start of the next run, before planning, retry the put-back, and block uploads and conflict prompts for that game until it succeeds. Set a `lastError` that says the save may be incomplete and a copy exists. Consider a "restore safety copy" action.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

When the put-back fails too, the game's record keeps the copy's path (GameRecord.pendingPutBack) and a lastError saying the save from before goes back on the next sync. EmulatorSync writes pending copies back before planning (PutBacks.pending), and a game still waiting for its copy is left out of the backup and two-way plans. Tests: PullRunnerTest.failedPutBackIsRetriedFirst, EmulatorSyncTest.pendingPutBackGoesBackBeforePlanning, EmulatorSyncTest.gameWaitingForItsPutBackIsNotUploaded.
