---
# savehalla-00rk
title: The status service polls disk and restarts the helper without backing off
status: completed
type: task
priority: normal
tags:
    - pr-4
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Read stores from memory and back off up to a few minutes.

PR 4: Background work, sign-in and screens. Found by: App code review (app:S10).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S10: The status service polls and reconnects without backing off

`P/service/SyncStatusService.kt:86-98,157-166`. Every 5 s, all day, it queries WorkManager and parses settings, records (several times) and pending answers from disk. When the helper can't start it runs the root command again about every 20 s. Confirmed; battery cost not measured. Fix: cache values in `JsonFileStore` or expose flows, use WorkManager's flow, and back off up to a few minutes.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

JsonFileStore keeps the value it last read or wrote and parses the file again only when it changed. The status service follows WorkManager's flow. It looks for a running helper every 10 seconds, but runs the root command again only after 20 seconds, then twice as long each time up to 5 minutes (StartBackoff).
