---
# savehalla-hwww
title: When the helper can't start, the sync job reports success and the close is never backed up
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:32:03Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: App code review (code-app S4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S4: `P/work/SyncEmulatorWorker.kt:68-76`

When the helper can't be started, the worker returns `Result.success()`. The close that triggered it is never backed up until the 6-hour check, even for transient `NoReply`/`Failed`. Fix: return `Result.retry()` for those and keep `success` for `NoRoot`/`NeedsPlayer`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SyncEmulatorWorker returns Result.retry() when the helper start failed or got no reply (LaunchResult.worthRetrying), and success for no root, a refusal or a start file to run. Test: LaunchNoticeTest.startsThatMayWorkNextTimeAreRetried.
