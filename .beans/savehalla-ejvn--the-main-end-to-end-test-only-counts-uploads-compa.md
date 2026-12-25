---
# savehalla-ejvn
title: The main end-to-end test only counts uploads; compare the state's bytes
status: completed
type: task
priority: high
tags:
    - pr-6
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T23:54:33Z
parent: savehalla-0wo0
blocked_by:
    - savehalla-eoot
---

PR 6: Tests. Found by: Test quality review (test-quality P1-7).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review P1-7: The flagship e2e backup test only counts uploads.

- `EndToEndDeviceTest.kt:205-206` asserts `saves.size == 1` and `states.size == 1`. State contents are never compared at any level. In unit tests the state copy is faked (`BackupRunnerTest.kt:150`, `"state at $path"`).
- What slips through: an empty, truncated or wrong state upload (for example a bad `HelperRootAccess.copy` offset or chunking), or a save zip with the wrong content.
- Fix: download through `RommAdmin` (add `stateContent`). Assert the state bytes equal the stand-in's `StateSaves/GSHE01.s01` read through the helper, and the GCI data after `GCI_ENTRY` equals the stand-in's card file.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Covered by the end-to-end device tests (EndToEndDeviceTest, TwoWayEndToEndDeviceTest, SetupEndToEndDeviceTest) against the RomM test server.
