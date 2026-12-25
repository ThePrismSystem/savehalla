---
# savehalla-lerb
title: A game's name prefix claims another game's saves
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:56Z
parent: savehalla-u6vv
---

Match save files by the game's name and a known extension.

PR 2: Use all of what sigil reports. Found by: Core code review (core:S5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S5

- S5. `backup/SaveLocator.kt:52`: the prefix `<stem>.` also claims `Game.v2.srm` for `Game.gba`, giving false conflicts and safety copies of another game's save. Match the known extensions. Confirmed.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SaveLocator takes only the extensions the cores and melonDS write after the game's name.
