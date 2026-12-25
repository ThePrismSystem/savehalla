---
# savehalla-iggz
title: 'End-to-end: upload a game RomM lacks'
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

PR 6: Tests. Found by: Test quality review (test-quality T7).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review T7: Test quality review

**E2E, uploading a game RomM lacks.** Sign in with `roms.write`, drop a tiny uniquely named `.gba` into the games folder, and run `UploadGamesWorker`. Poll RomM until the file appears with an md5 equal to `FileHasher`'s, and assert the upload record clears its "waiting for scan" state.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Covered by the end-to-end device tests (EndToEndDeviceTest, TwoWayEndToEndDeviceTest, SetupEndToEndDeviceTest) against the RomM test server.
