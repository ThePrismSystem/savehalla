---
# savehalla-nyap
title: A save made while other games are pulled is recorded as synced
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-25T19:30:09Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Record a pulled save as it was right after its own restore, not as it is at the end of the run.

PR 1: Answers, restores and writes under a running game. Found by: Test coverage review (tests:T7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review T7: A save made during a pull run is recorded as already synced (bug, narrow window + gap)

`core/sync/TwoWaySync.kt:213-262`
After pulls, the files are rescanned and recorded as pulled. If the player starts the emulator after its save comes down and saves while a later download runs, that new save is recorded as unchanged and isn't uploaded until the file changes again. A later pull should still be stopped by sigil's own change check, so this is a missed backup more than an overwrite.
`emulatorStartedDuringPullsDefersTheRest` sets up this moment but never changes the file.
Add: in `afterRestore`, also write "played on"; expect the next sync to upload it.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A pulled save's files are recorded right after its own restore.
