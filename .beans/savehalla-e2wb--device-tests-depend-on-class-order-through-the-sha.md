---
# savehalla-e2wb
title: Device tests depend on class order through the shared root helper
status: completed
type: task
priority: high
tags:
    - pr-1
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T14:44:47Z
parent: savehalla-0wo0
---

PR 1: Stop silent data problems. Found by: Test quality review (test-quality P1-5).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Test quality review P1-5: Device tests share one root helper, and one test replaces it, so results depend on run order.

- `ScriptStarterDeviceTest.kt:55-74` stops the helper device-test.sh started and starts a new one from the start file (starter `script`). It doesn't put the original back.
- `HelperDeviceTest.kt:84` asserts `starter == "external"`. That only holds because `helper.*` classes run before `start.*`.
- `SyncStatusServiceDeviceTest` (`service.*`) needs a running helper and skips if there isn't one (P1-4). It happens to run before `start.*` today.
- What slips through: renaming a package, adding a class that sorts after `start.*`, or a failed `su 0 sh` restart. Any of these turns into a spurious failure or a silent skip somewhere else.
- Fix: have ScriptStarterDeviceTest restore an "external" helper in `@After`, or run it in its own `am instrument -e class` pass after the others. Drop the `"external"` assertion, or make it accept the starters device-test.sh can produce.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

ScriptStarterDeviceTest replaces the shared helper with one it starts itself, so device-test.sh now runs it last, in its own am instrument pass (-e class), and excludes it from the main pass (-e notClass). HelperDeviceTest's external-starter check then holds whatever order the runner picks.
