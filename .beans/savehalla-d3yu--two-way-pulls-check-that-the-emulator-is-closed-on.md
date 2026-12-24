---
# savehalla-d3yu
title: Two-way pulls check that the emulator is closed only once, before downloading
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:14:14Z
parent: savehalla-03b8
---

PR 3: Two-way sync and the launch check. Found by: App code review (code-app S5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S5: Two-way pull TOCTOU (`P/work/SyncEmulatorWorker.kt:163` → `TwoWayPulls`)

"Running" is checked once, then download and restore follow. An emulator launched during the pull reads a half-restored set, and with I1 it isn't even held. Fix: ask the helper to hold `pkg` for the pull's duration, or re-check before each game.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Re-checking running() before every pull narrows the gap to one download; holding the emulator for the pull is left out because the close sync isn't a launch. Test: TwoWaySyncTest.emulatorStartedDuringPullsDefersTheRest.
