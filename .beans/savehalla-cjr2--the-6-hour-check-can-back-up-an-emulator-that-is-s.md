---
# savehalla-cjr2
title: The 6-hour check can back up an emulator that is still open
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:33:29Z
parent: savehalla-9d3c
---

With the service stopped it doesn't know what's running and may upload a half-written save.

PR 4: Background work, sign-in and stored state. Found by: App code review (code-app S3).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S3: `P/work/PeriodicCheckWorker.kt:20-23`

When the service isn't running, `RunningEmulators.packages` is empty, so the 6-hour check backs up emulators that are open and may upload a half-written save. Fix: ask the helper (`Running`) instead.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

PeriodicCheckWorker enqueues its syncs with check = true; such a sync asks the helper (session::sees) and is skipped with SkipReason.RUNNING when the emulator is open. Test: EmulatorSyncTest.checkSkipsAnEmulatorThatIsRunning.
