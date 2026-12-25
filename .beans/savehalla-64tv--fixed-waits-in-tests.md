---
# savehalla-64tv
title: Fixed waits in tests
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-25T22:31:24Z
parent: savehalla-gd6p
---

Poll where a test waits a fixed time.

PR 7: Tests, scripts and CI. Found by: Test coverage review (tests:flaky).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review flaky: Flakiness

No ignored tests. `device-test.sh` fails a run that skips a test, and bats covers that. Core tests inject clocks, and device waits poll with deadlines. Points to watch:
- `HelperSessionTest` uses real 100-200 ms timeouts with wide margins.
- `SettingsViewModelDeviceTest` waits a fixed 1 s for StrictMode, so a late report passes unseen.
- `HelperHoldDeviceTest` waits a fixed 4 s to prove the process is still held.
- Device tests share one `SyncGraph` and one helper, so they depend on `EndToEnd.reset()`.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The StrictMode test writes a marker of its own and waits for the report of that, which comes after any earlier one. The hold test checks the process all through the four seconds. HelperSessionTest's short timeouts and the shared SyncGraph stay: the first test timeouts themselves, and each run resets the second.
