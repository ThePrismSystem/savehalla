---
# savehalla-1yqm
title: A core's folder can stay recorded as the save root
status: completed
type: bug
priority: low
tags:
    - pr-8
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-25T22:49:21Z
parent: savehalla-v9ew
---

Record only the emulator's own root.

PR 8: Docs, types and simplification. Found by: Simplification review (simplify:P1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Simplification review P1

- **Wrong save root can stay recorded (low).** C/sync/EmulatorSync.kt:426 writes each core group's folder to `saveRoots[pkg]`, and line 471 writes the real root afterwards. If a later group throws (the helper goes away, RomM refuses the token), the group's folder stays, and the Emulators screen and the "Last time they were in" message (line 324-327) show it. Write it at 426 only when `group == null`.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A core's run no longer writes its folder as RetroArch's save root; the whole run notes RetroArch's own at the end. A test cuts a run off between two cores.
