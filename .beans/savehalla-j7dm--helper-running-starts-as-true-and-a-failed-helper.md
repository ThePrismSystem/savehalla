---
# savehalla-j7dm
title: Helper running starts as true, and a failed helper start is silent
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T17:50:19Z
parent: savehalla-i33f
---

PR 2: Security and the root helper. Found by: Silent failure review (silent-failures I11).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I11: "Helper running" defaults to true, and a failed helper start is silent

- `app/work/SyncGraph.kt:81`, `app/work/StartHelperWorker.kt:88-92`
- Scenario: in WHEN_NEEDED mode (no status service), or before the service connects, the helper fails to start at boot or after Watch with Denied, Failed, NoReply or NoRoot. `StartHelperWorker` returns `failure()` with no notification and never sets `helperRunning=false`. Nothing watches emulator closes, while the Status screen says "Every save is in RomM." until a 6-hourly check happens to run.
- Fix: start `helperRunning` as unknown or false and set it from `StartHelperWorker`. Post `HELPER_STOPPED` on every non-Running result there.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SyncGraph.helperRunning starts false. StartHelperWorker sets it from its launch result and, like SyncEmulatorWorker, posts HELPER_STOPPED (or the start file notice) for every result that isn't Running, through LaunchResult.notice(). Test: LaunchNoticeTest.everyStartThatDoesntRunTheHelperSaysSo.
