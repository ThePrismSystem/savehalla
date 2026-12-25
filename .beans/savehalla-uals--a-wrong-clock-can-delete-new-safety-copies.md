---
# savehalla-uals
title: A wrong clock can delete new safety copies
status: completed
type: bug
priority: low
tags:
    - pr-1
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Copies made while the clock was wrong are deleted once it is set.

PR 1: Answers, restores and writes under a running game. Found by: Core code review (core:S6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S6

- S6. `sync/SafetyCopies.kt:61-76`: age comes from the wall clock, so copies made while a device's clock was at 1970 are pruned once it's set. Plausible.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Nothing is pruned before the clock is set, and copies with impossible times age from now.
