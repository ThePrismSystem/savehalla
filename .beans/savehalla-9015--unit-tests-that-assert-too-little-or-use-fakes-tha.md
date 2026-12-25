---
# savehalla-9015
title: Unit tests that assert too little or use fakes that hide bugs
status: completed
type: task
priority: normal
tags:
    - pr-6
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-25T00:39:34Z
parent: savehalla-0wo0
---

PR 6: Tests. Found by: Test quality review (test-quality S1, test-quality S2, test-quality S3, test-quality S6, test-quality S11).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review S1: Test quality review

`VersionsTest.kt:195` (`saveThatChangedOnTheDeviceMeanwhileIsNotRestoredOver`) only asserts `Failed`. Its fake `Restorer` (`VersionsTest.kt:118`) writes the file even when it returns `Conflict`, so the test can't show what its name claims. Fix: write only on `Restored`, and assert the file still reads `"old save"`.

### Test quality review S2: Test quality review

`EmulatorSyncTest.kt:317-323` (`gamesHashedToMatchAreKeptInTheLibrary`) and `LibraryScannerTest.kt:82` only assert `hashes` is non-null. A wrong hash, such as one of the wrong bytes or the wrong algorithm, would pass. Fix: assert it equals `FileHasher.hash(disc)`, and that the game matched ROM 9.

### Test quality review S3: Test quality review

The `saveSource` fake in `EmulatorSyncFixture.kt:269-275` ignores `slot` and `romIds`. The two-way tests in EmulatorSyncTest therefore can't catch the wrong slot being listed. `TwoWaySyncTest.FakeSource` does filter, so copy it. Separately, `EmulatorSyncFixture.kt:205` returns a `null` state hash, but real RomM always returns one (`RommIntegrationTest.kt:230`), so EmulatorSync only ever runs the null-hash branch.

### Test quality review S6: Test quality review

`BackupRunnerTest.kt:357` (`conflictRecordsAndContinues`) runs in backup-only mode. In that mode the runner always sends `overwrite=true` (`BackupRunnerTest.kt:349`), and RomM doesn't answer 409 then (`RommIntegrationTest.kt:184-185`). The test covers an answer the real server can't send. Set `mode = TWO_WAY`.

### Test quality review S11: Test quality review

`EmulatorCatalogTest.kt:10-12` (`namesEachPackage`) checks one name plus `size >= 30`. Assert that every package in every definition has a name.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Tightened in Task 6.5 (PR 6): see the ledger for what each finding became.
