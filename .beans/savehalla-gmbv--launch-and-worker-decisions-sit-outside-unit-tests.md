---
# savehalla-gmbv
title: Launch and worker decisions sit outside unit tests
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:31:24Z
parent: savehalla-gd6p
---

Move the plain logic to core.

PR 7: Tests, scripts and CI. Found by: Test coverage review (tests:S7).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review S7

- **S7. LaunchGuard and SyncEmulatorWorker decisions are `@DeviceOnly`.** `changedHere`, `tell`, `report`, `newGameError` and the overlay-refused path are plain logic. End to end, only A at launch is tried. Move them to core.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

What a run or a launch popup's answer tells the player is worked out in core, in Attention.kt, with unit tests. changedHere had already gone. What's left in LaunchGuard and the worker calls Android or the helper.
