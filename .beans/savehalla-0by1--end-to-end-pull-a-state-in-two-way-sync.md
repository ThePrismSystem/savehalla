---
# savehalla-0by1
title: 'End-to-end: pull a state in two-way sync'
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
    - savehalla-l0tc
---

PR 6: Tests. Found by: Test quality review (test-quality T9).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review T9: Test quality review

**E2E, state pull in two-way.** The admin uploads a state for slot 2. A closed-emulator sync writes it into `StateSaves` through the helper with identical bytes. Then make P1-7's content assertions.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Covered by the end-to-end device tests (EndToEndDeviceTest, TwoWayEndToEndDeviceTest, SetupEndToEndDeviceTest) against the RomM test server.
