---
# savehalla-1986
title: Signing in again doesn't back up the closes dropped while signed out
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:34:55Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: Test coverage review (tests S9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review S9: Test coverage review

Signing in again after SignedOut does not re-enqueue the closes that were dropped while signed out. Nothing tests that backups resume before the periodic check.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

AccountRepository calls onSignedIn with the settings after each sign-in; SyncGraph queues a sync of every watched emulator it backs up. Test: AccountRepositoryTest.signingInAgainBacksUpWhatWaited.
