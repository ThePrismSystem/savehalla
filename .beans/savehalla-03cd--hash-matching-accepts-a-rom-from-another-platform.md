---
# savehalla-03cd
title: Hash matching accepts a ROM from another platform
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:51:52Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: Test coverage review (tests S6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review S6: Test coverage review

`RommCatalog.byHash` (`android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/match/RommCatalog.kt:18`) does not filter by platform. A single hash hit on another platform's ROM is accepted as a match, and no test pins that down.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

RommCatalog.byHash takes the game's platform and keeps only ROMs on it (any platform when the game's is unknown). Tests: MatcherTest.hashMatchOnAnotherPlatformIsIgnored, gameOfUnknownPlatformMatchesAHashAnywhere.
