---
# savehalla-71vk
title: 'Device test: find a moved save folder by reading the emulator''s settings through the helper'
status: completed
type: task
priority: normal
tags:
    - pr-6
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-25T00:16:50Z
parent: savehalla-0wo0
blocked_by:
    - savehalla-eoot
---

PR 6: Tests. Found by: Test quality review (test-quality T10).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review T10: Test quality review

**Device, moved save root through the helper.** Give the stand-in a definition with `saveRootFrom` pointing at a prefs XML in its private `/data/data` folder. Assert the sync reads the XML through the helper and uploads from the redirected folder.

CI also needs the P1-4 fix: make any skipped device test fail the `android-device` job.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Covered by device tests: SyncWorkerEndToEndDeviceTest, HelperStartDeviceTest and EndToEndDeviceTest.aSaveFolderTheEmulatorsSettingsNameIsSynced.
