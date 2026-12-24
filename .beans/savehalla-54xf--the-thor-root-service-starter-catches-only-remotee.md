---
# savehalla-54xf
title: The Thor root service starter catches only RemoteException
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T17:50:20Z
parent: savehalla-i33f
---

PR 2: Security and the root helper. Found by: App code review (code-app S8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review S8: `P/start/ThorServiceStarter.kt:28-33`

Only `RemoteException` is caught. `transact` rethrows a remote `SecurityException`/`IllegalStateException` (for example, if a firmware update adds a caller check), and from `SyncStatusService.keepConnected` that crashes the app. Fix: catch `RuntimeException` and return `Failed`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

HelperLauncher turns any RuntimeException a starter throws into Failed and goes on to the next starter; ThorServiceStarter also catches what transact passes on. Test: HelperLauncherTest.thorStarterRuntimeErrorIsFailed.
