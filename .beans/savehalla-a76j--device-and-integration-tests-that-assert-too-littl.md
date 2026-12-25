---
# savehalla-a76j
title: Device and integration tests that assert too little or leak state
status: completed
type: task
priority: normal
tags:
    - pr-6
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T00:39:34Z
parent: savehalla-0wo0
---

PR 6: Tests. Found by: Test quality review (test-quality S7, test-quality S8, test-quality S9, test-quality S10, test-quality S12).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review S7: Test quality review

`SyncStatusServiceDeviceTest.kt:72-81` force-stops and restarts the stand-in in a loop, with a 1 s `Thread.sleep`, until the service notices it. That retry hides whether `catchUp` replay works for an emulator started right after the service begins watching. Start it once after the watch is confirmed, and assert it is seen.

### Test quality review S8: Test quality review

`SigilAdapterDeviceTest.kt:78-86` only checks for non-empty values. `SigilAdapterDeviceTest.kt:147` (`collectAfterEditIsChanged`) doesn't assert `contentHash` changed, and two-way uses that hash as its token. Add `assertNotEquals(first.contentHash, second.contentHash)`.

### Test quality review S9: Test quality review

`RommIntegrationTest.kt:120` (`uploadSaveKeepsOnlyTheLimit`) only checks the count. Assert that the two kept are the newest. `listsEveryVersionInASlot` (`RommIntegrationTest.kt:105`) could assert `Versions.list` returns newest first and that `RommTime.epochMs(updatedAt)` parses the real server's format. Fixtures use `"2026-12-23T10:00:00"`, and ordering is a string comparison (`TwoWayPlanner.kt:28`, `Versions.kt:81`).

### Test quality review S10: Test quality review

Each integration test uses its own slot, and states are picked with `.single { fileName == name }`. So they can't tell whether RomM honours `rom_ids` (`RommSaveSync.kt:37,45`). Upload saves for both the disc and the cartridge in one slot, and assert only the disc's comes back.

### Test quality review S12: Test quality review

`EndToEndDeviceTest.kt:111-126` (`reset`) doesn't cancel WorkManager work. A retrying `sync-<pkg>` run left over from one test can run inside the next. Call `cancelAllWork()` and `pruneWork()` in `reset()`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Tightened in Task 6.5 (PR 6): see the ledger for what each finding became.
