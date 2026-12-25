---
# savehalla-i5by
title: A pulled state can replace one made during the run
status: completed
type: bug
priority: high
tags:
    - pr-1
created_at: 2026-12-25T19:30:09Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Compare the state file with the one the decision used before writing over it.

PR 1: Answers, restores and writes under a running game. Found by: Core code review (core:I10).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review I10: A pulled save state can overwrite one made during the run

Confirmed from the code; the timing is plausible.

- `sync/PullRunner.kt:259-292` writes the state without checking the file against the snapshot the decision used. Saves have sigil's guard; states have none. `sync/TwoWayPulls.kt:97` only asks whether the emulator runs now.
- Scenario: a run with large uploads takes minutes. The player opens the emulator, saves to slot 1 and closes it. Then the planned pull of slot 1 replaces the new state; only the safety copy has it.
- Fix: before writing, compare the file's size and time with the plan's entry, and return `Conflict` on a difference.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A state pull compares the file with the one the plan saw and reports a conflict when it differs.
