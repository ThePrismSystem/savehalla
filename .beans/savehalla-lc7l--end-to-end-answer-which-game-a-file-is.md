---
# savehalla-lc7l
title: 'End-to-end: answer which game a file is'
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
---

PR 6: Tests. Found by: Test quality review (test-quality T8).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review T8: Test quality review

**E2E, asking which game.** Put two ROMs with the same title ID in the test library. Assert `pending` asks. Answer through `WhichGameViewModel` and assert the re-run uploads to the chosen ROM ID.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Covered by the end-to-end device tests (EndToEndDeviceTest, TwoWayEndToEndDeviceTest, SetupEndToEndDeviceTest) against the RomM test server.
