---
# savehalla-surx
title: A failed run drops the runs queued behind it
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

End a run that noted its problem as done, and retry a helper start worth retrying.

PR 4: Background work, sign-in and screens. Found by: App code review (app:S1, app:S9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S1: A run that fails drops the runs queued behind it

`P/work/SyncEmulatorWorker.kt:113`, `P/work/StartHelperWorker.kt:47`. `Result.failure()` also fails every BLOCKED dependent. APPEND_OR_REPLACE only helps work enqueued after the failure. A close or conflict answer queued during a run that ends in `RunFailure.Stop` waits for the next check, and a setting changed during a helper start that is then refused is not applied, contrary to the comment on `StartHelperWorker.enqueue`. Confirmed. Fix: return `Result.success()` once the problem is noted.

### App code review S9: A failed helper start at boot isn't tried again

`P/work/StartHelperWorker.kt:47`. With "Only when needed" there is no service loop, so one `NoReply` or `Failed` at boot leaves the helper off until the 6-hour check or a tap. `worthRetrying()` exists and isn't used here. Confirmed. Fix: return `Result.retry()` when it is true.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A sync that noted its problem and a helper start that can't work end as done, so nothing queued behind them is dropped. A start that may work later is tried again up to 5 times.
