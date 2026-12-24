---
# savehalla-eoot
title: CI passes when device and end-to-end tests skip themselves
status: completed
type: task
priority: high
tags:
    - pr-1
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T14:44:47Z
parent: savehalla-0wo0
---

device-test.sh only looks for OK, which JUnit also prints when tests skipped. Every new device and end-to-end test depends on this being fixed first.

PR 1: Stop silent data problems. Found by: Test quality review (test-quality P1-4).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review P1-4: The end-to-end test and four other device tests can skip silently while CI stays green.

- Skips: `EndToEndDeviceTest.kt:138`, `SyncStatusServiceDeviceTest.kt:52`, `HelperWakeDeviceTest.kt:48`, `ScriptStarterDeviceTest.kt:59` and `WakeDeviceTest.kt:17` all use `assumeTrue`.
- `scripts/device-test.sh:77` only greps for `^OK (`. JUnit counts assumption failures as passes, so `am instrument` still prints `OK (N tests)`.
- What slips through: if the env file path changes (TMPDIR, STATE_DIR) or the arguments stop being passed, the only full-flow coverage (setup, backup, two-way, restore) disappears from CI without a red build.
- Fix: in CI, have device-test.sh fail when `ROMM_TEST_URL` can't be found, pass `-e requireAll true`, and switch the tests to `check(...)` when that argument is set. Alternatively, fail the script when the raw output contains `AssumptionViolatedException`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

device-test.sh runs am instrument in raw mode and fails when any test reports an assumption skip (status code -4), naming the skipped tests. instrument_passed is covered by tests/device-test.bats. The script now runs main only when executed, so bats can source it without touching a device.
