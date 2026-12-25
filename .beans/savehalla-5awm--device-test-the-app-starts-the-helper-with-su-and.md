---
# savehalla-5awm
title: 'Device test: the app starts the helper with su and restarts one from another version'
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
    - savehalla-e2wb
---

PR 6: Tests. Found by: Test quality review (test-quality T6).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review T6: Test quality review

**Device, helper start through the app.**
   - Stop the external helper and run `StartHelperWorker` with starter `su` (google_apis has `su`). Assert the hello shows starter `su` and version equal to `VERSION_CODE`.
   - Start an external helper with `--version 0`. Assert `ensureRunning` restarts it.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Covered by device tests: SyncWorkerEndToEndDeviceTest, HelperStartDeviceTest and EndToEndDeviceTest.aSaveFolderTheEmulatorsSettingsNameIsSynced.
