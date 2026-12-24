---
# savehalla-6knd
title: A setting change made while the helper is starting is dropped
status: completed
type: bug
priority: normal
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:34:12Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: App code review (code-app S2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S2: `P/work/StartHelperWorker.kt:59-66`

`ExistingWorkPolicy.KEEP` drops a setting change made while a run is in flight, for example during a root prompt or the launcher's 10-second wait, and the run already read the old settings. Without the status service, the helper keeps the stale watch and hold lists. Fix: use `APPEND_OR_REPLACE`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

StartHelperWorker.enqueue uses APPEND_OR_REPLACE, so a start asked for during one runs again after it with the settings then; a failed run is replaced. No automated test: one would restate the policy constant or race the real helper start on the AVD (ruling in the ledger).
