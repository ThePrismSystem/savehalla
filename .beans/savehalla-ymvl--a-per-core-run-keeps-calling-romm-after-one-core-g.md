---
# savehalla-ymvl
title: A per-core run keeps calling RomM after one core group is signed out or told to retry
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:14:14Z
parent: savehalla-03b8
---

PR 3: Two-way sync and the launch check. Found by: Core code review (code-core S8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S8: Core code review

`core/sync/EmulatorSync.kt:386`: `CoreRun` keeps running the other core groups after one returns `SignedOut`/`Retry`, which repeats failing RomM calls. Stop at the first non-Done outcome.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

CoreRun stops at the first core group whose outcome isn't Done. Test: EmulatorSyncGroupsTest.signedOutCoreStopsTheRun.
