---
# savehalla-k10i
title: The routed root access is built three times
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B11).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B11: `RoutedRootAccess(HelperRootAccess(session), LocalRootAccess())` is built three times

- `app/work/SyncEmulatorWorker.kt:91`, `app/launch/LaunchGuard.kt:59`, `app/ui/versions/VersionsViewModel.kt:158`
- **Change:** add a `HelperRootAccess.routed(session)` factory in `HelperRootAccess.kt`.
- **Why:** sync, launch check and restore should reach save roots the same way.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

routedAccess(session) in HelperRootAccess.kt builds the routed root access for sync, launch and restore.
