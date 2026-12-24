---
# savehalla-esvx
title: 'End-to-end: resolve a conflict both ways'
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
    - savehalla-iy9e
---

PR 6: Tests. Found by: Test quality review (test-quality T3).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review T3: Test quality review

**E2E, conflict resolution.** In two-way mode the stand-in writes, then "Odin" uploads a newer save, then the stand-in closes.
   - Assert a `Conflict` record appears.
   - Answer **Keep RomM** through `ConflictViewModel`. Assert the loaded card data equals Odin's, a safety copy holds the local save, and the conflict is cleared.
   - Repeat with **Keep device**. Assert RomM's newest autosave equals the local data, uploaded with overwrite.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Covered by the end-to-end device tests (EndToEndDeviceTest, TwoWayEndToEndDeviceTest, SetupEndToEndDeviceTest) against the RomM test server.
