---
# savehalla-sj5b
title: Versions gives the wrong reason when a restore can't run
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:21:22Z
parent: savehalla-03b8
---

For RetroArch and WatermelonDS games it says the emulator doesn't list the game, and a conflict is reported the same way.

PR 3: Two-way sync and the launch check. Found by: Core code review, Silent failure review (silent-failures M10, code-core S9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M10: Silent failure review

`core/sync/Versions.kt:46-50`: `glance()` is null for per-core and melonDS emulators, so restoring a version for a RetroArch or melonDS game always reports "The emulator doesn't list this game."

### Core code review S9: Core code review

`core/sync/Versions.kt:160`: `PullOutcome.Conflict` is reported as "The emulator doesn't list this game", which is misleading if it ever happens.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.



Note (2026-12-24): restoring RetroArch and WatermelonDS games is now built by savehalla-ar58, so this bean covers only the conflict message.

## Summary of Changes

Versions maps PullOutcome.Conflict to its own message: 'The save on this device changed since the last sync, so it wasn't replaced. Try again after the next sync.' Test: VersionsTest.conflictIsReportedAsAConflict. The RetroArch/melonDS half is ar58 (Task 3.10).
