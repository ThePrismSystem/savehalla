---
# savehalla-eete
title: 'End-to-end: a launch with nothing changed asks nothing'
status: completed
type: task
priority: normal
tags:
    - pr-6
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T23:54:33Z
parent: savehalla-0wo0
blocked_by:
    - savehalla-eoot
    - savehalla-eeol
---

PR 6: Tests. Found by: Test quality review (test-quality T2).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review T2: Test quality review

**E2E, two-way steady state.** Extend `twoWayOffersRommsNewerSaveAtLaunch`: after the final upload, start the stand-in again. Assert the popup never takes focus, the hold is released, there is no new safety copy, and `records.conflicts` stays empty.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Covered by the end-to-end device tests (EndToEndDeviceTest, TwoWayEndToEndDeviceTest, SetupEndToEndDeviceTest) against the RomM test server.
