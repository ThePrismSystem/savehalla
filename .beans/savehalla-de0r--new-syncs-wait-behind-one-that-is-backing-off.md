---
# savehalla-de0r
title: New syncs wait behind one that is backing off
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Replace a sync waiting to retry with the new one.

PR 4: Background work, sign-in and screens. Found by: App code review (app:I4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I4: After RomM has been unreachable, closes and "Upload now" can wait up to 5 hours

- Where: `P/work/SyncEmulatorWorker.kt:219-231`.
- Path: all syncs of a package are unique work with `APPEND_OR_REPLACE` and exponential backoff from 30 s. A sync waiting out its backoff is still ENQUEUED, so new work is appended as BLOCKED behind it. That covers closes, "Upload now", conflict answers, profile picks, sign-in and the 6-hour check. WorkManager 2.12.0 caps backoff at 18,000,000 ms (5 h).
- Failure: the handheld is away from home with internet but no route to RomM. After about two hours of retries the waits are hours long. Back home the player closes a game or taps "Upload now" and nothing happens until the old backoff ends. In two-way sync, another device then plays from an old save.
- Confidence: confirmed.
- Fix: when the existing work is ENQUEUED with `runAttemptCount > 0`, enqueue with REPLACE; keep APPEND_OR_REPLACE when it is RUNNING. Also consider a lower retry cap.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A new sync replaces one that waits to try again and otherwise joins behind the others (joinPolicy). The same goes for helper starts.
