---
# savehalla-nlb6
title: Drop the located field that copies the plan's entries
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify A4).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review A4: `located` is a second copy of `plan.entries` keys; three callers already rebuild it from `plan.entries`

- `core/sync/EmulatorSync.kt:403-430` (`Scan.plan`) returns `Triple(targets, located, plan)`. `BackupPlanner.plan` builds `entries[path]` by mapping `located[path]` over the same snapshot, so `plan.entries[path].keys` equals `located[path]` in the same order.
- `glance` drops it (`EmulatorSync.kt:177`, `val (targets, _, plan)`). Three sites rebuild it from `plan.entries[path].orEmpty().keys.toList()`:
  - `core/sync/Versions.kt:52-56`
  - `app/launch/LaunchGuard.kt:69-73`
  - `TwoWayPulls`, which reads it from `TwoWayInput.located` (`core/sync/TwoWaySync.kt:29`, `core/sync/TwoWayPulls.kt:55`)
- **Change:**
  - Add `fun BackupPlan.located(path: String): List<String> = entries[path].orEmpty().keys.toList()`.
  - Make `Scan.plan` return `Pair(targets, plan)` and drop `TwoWayInput.located`.
  - Use `located()` at the three sites. `TwoWaySyncTest.kt:235` passes `located` and needs the one-argument change.
- **Why:** this removes a parallel data path and a constructor parameter. Pulls, launch pulls and version restores then provably use the same file list for the safety copy.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

BackupPlan.located(path) reads a game's save files from the plan; TwoWayInput's copy is gone.
