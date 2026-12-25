---
# savehalla-04z4
title: 'End-to-end: sign-in denied in RomM'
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

PR 6: Tests. Found by: Test quality review (test-quality T5).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review T5: Test quality review

**E2E, rejected sign-in.** Deny the code through `api/auth/device/deny`. Assert the denied copy appears, no token is stored, and "try again" returns to the address step.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Covered by the end-to-end device tests (EndToEndDeviceTest, TwoWayEndToEndDeviceTest, SetupEndToEndDeviceTest) against the RomM test server.
