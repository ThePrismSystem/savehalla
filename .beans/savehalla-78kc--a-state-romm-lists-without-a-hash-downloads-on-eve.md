---
# savehalla-78kc
title: A state RomM lists without a hash downloads on every run
status: completed
type: bug
priority: low
tags:
    - pr-1
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Remember such a state by its ID and time.

PR 1: Answers, restores and writes under a running game. Found by: Core code review (core:S4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S4

- S4. `sync/TwoWayPlanner.kt:128-146`: a state RomM lists without a hash always counts as changed there, so it downloads on every run and conflicts on every local change. Use the state's ID and `updatedAt` as the base. Confirmed logic; when RomM omits a hash wasn't checked.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A state without a hash is remembered by its ID and time.
