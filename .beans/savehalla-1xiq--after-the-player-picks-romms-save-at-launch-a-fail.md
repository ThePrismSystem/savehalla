---
# savehalla-1xiq
title: After the player picks RomM's save at launch, a failed pull is ignored
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:10:47Z
parent: savehalla-03b8
---

PR 3: Two-way sync and the launch check. Found by: Silent failure review (silent-failures I4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I4: After the player picks "use RomM's save" at launch, a failed pull is ignored

- `app/launch/LaunchPrompt.kt:57`
- Scenario: only `PullOutcome.Conflict` is handled. `Retry` (RomM unreachable) and `SignedOut` write nothing at all, and `Failed` only sets `lastError`. The emulator resumes on the old save with no message, and the player plays on it believing they have RomM's copy. The mistake shows up only after the session, as a conflict.
- Fix: on any non-Pulled outcome, show it in the popup before resuming (or post a notification), record a conflict as the timeout path does, and call `markSignedOut()` on SignedOut.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

LaunchAnswer records every pull A asked for that didn't come down (Conflict, Failed, Retry, SignedOut) as a conflict and returns the outcomes; LaunchGuard marks the account signed out and notifies on SignedOut, and posts a conflict notification for the others. Tests: LaunchAnswerTest.pullsThatDidntComeDownWaitAsConflicts, LaunchPopupDeviceTest.failedPullIsRecordedAsAConflict.
