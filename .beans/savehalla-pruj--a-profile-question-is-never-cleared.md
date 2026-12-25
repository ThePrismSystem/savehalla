---
# savehalla-pruj
title: A profile question is never cleared
status: completed
type: bug
priority: low
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:56Z
parent: savehalla-u6vv
---

Drop the stored choices once a run finishes.

PR 2: Use all of what sigil reports. Found by: Type design review (types:T10).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review T10: profileChoices is never cleared

`C/sync/EmulatorSync.kt:422-427` only adds. If the emulator later has one profile, or its own setting names one, a `Done` run leaves the entry and `C/status/StatusModel.kt:80` keeps counting an answer needed. Remove the package's entry on Done.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A finished run clears the profile question unless the player picked one of its choices.
