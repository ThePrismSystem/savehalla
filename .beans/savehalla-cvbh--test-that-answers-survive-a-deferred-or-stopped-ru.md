---
# savehalla-cvbh
title: Test that answers survive a deferred or stopped run, and state-slot answers
status: completed
type: task
priority: normal
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:03:24Z
parent: savehalla-0wo0
---

PR 3: Two-way sync and the launch check. Found by: Test coverage review (tests S1).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test coverage review S1: Test coverage review

Answers survive a deferred or stopped run (`android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/TwoWaySync.kt:95,221`) and state-slot answers (KEEP_ROMM for `path#1`) are untested. Today a regression would only re-ask the player, but add `runningEmulatorWaitsForItsPull` with an answer present, and a Retry-mid-pull case.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Added TwoWaySyncTest.runningEmulatorKeepsItsAnswer (an answer present while the emulator runs), retryMidPullKeepsTheAnswers (a Retry mid-pull keeps answers) and stateAnswerKeepRommPullsTheState (a Keep RomM answer for state slot 1 pulls the state and is used up).
