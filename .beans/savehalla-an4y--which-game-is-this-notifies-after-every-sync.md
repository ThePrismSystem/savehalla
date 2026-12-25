---
# savehalla-an4y
title: Which game is this? notifies after every sync
status: completed
type: bug
priority: low
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Notify only about new questions.

PR 4: Background work, sign-in and screens. Found by: App code review (app:S13).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S13: "Which game is this?" notifies again on every sync

`P/work/SyncEmulatorWorker.kt:175`. It has no "is this new" check, unlike profiles, conflicts and errors, so a player who chose "Decide later" hears of it after each close. Confirmed. Fix: compare with the previous pending answers.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

PendingAnswers.firstNew picks a game that wasn't asked about after the run before.
