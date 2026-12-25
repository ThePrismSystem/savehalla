---
# savehalla-g96x
title: 'Device test: the sync job retries offline and signs out on a revoked token'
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
    - savehalla-3a2m
---

PR 6: Tests. Found by: Test quality review (test-quality T4).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review T4: Test quality review

**Device, `SyncEmulatorWorker` with `androidx.work:work-testing` (`TestListenableWorkerBuilder`).**
   - RomM URL pointed at a closed port: expect `Result.retry()`, and `graph.waiting` names the game.
   - Then the real server: expect `Result.success()` and the save in RomM.
   - Device token revoked through the RomM admin API: expect `settings.signedOut == true`, the SIGNED_OUT notification, and no upload.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Covered by device tests: SyncWorkerEndToEndDeviceTest, HelperStartDeviceTest and EndToEndDeviceTest.aSaveFolderTheEmulatorsSettingsNameIsSynced.
