---
# savehalla-7ewt
title: One error while waiting for approval ends sign-in, even after the player approved it
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:51:52Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: Test coverage review (tests S8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review S8: Test coverage review

In `DeviceSignIn` (`android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/signin/DeviceSignIn.kt:54`), a single `RommException` during polling aborts sign-in even after the player approved it in the browser. No test covers this.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

DeviceSignIn treats a retryable RommException on a poll as still pending and polls again until the code expires; a 4xx still ends the sign-in. Tests: DeviceSignInTest.oneFailedPollKeepsWaiting, pollRommRefusesEndsTheSignIn.
