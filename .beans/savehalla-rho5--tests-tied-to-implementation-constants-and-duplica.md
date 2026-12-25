---
# savehalla-rho5
title: Tests tied to implementation constants, and duplicated tests
status: completed
type: task
priority: low
tags:
    - pr-6
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-25T00:39:34Z
parent: savehalla-0wo0
---

PR 6: Tests. Found by: Test quality review (test-quality S4, test-quality S5).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review S4: Test quality review

Some assertions are coupled to implementation constants and would break on a correct refactor:
- `HelperLauncherTest.kt:214` expects `1 + 40` connects, which encodes the 250 ms poll interval.
- `EmulatorSyncTest.kt:170` expects `listOf(2_000L)` sleeps.
- `BackupRunnerTest.kt:265` and `BackupRunnerTest.kt:391` assert the exact event list, `"uploading null"` progress events included.

Assert the 10 s deadline, that a quiet wait happened, and the order of uploads instead.

### Test quality review S5: Test quality review

Two pairs of tests duplicate each other: `HelperRequestHandlerTest.kt:134` with `HelperRequestHandlerTest.kt:187`, and `RommClientTest.kt:347` with `RommClientTest.kt:379`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Tightened in Task 6.5 (PR 6): see the ledger for what each finding became.
