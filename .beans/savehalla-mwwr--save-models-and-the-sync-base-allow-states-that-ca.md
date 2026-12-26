---
# savehalla-mwwr
title: Save models and the sync base allow states that can't be
status: completed
type: task
priority: low
tags:
    - pr-8
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-25T22:49:22Z
parent: savehalla-v9ew
---

Exhaustive whens and one type for what was last synced.

PR 8: Docs, types and simplification. Found by: Type design review (types:T14, types:T15).

## Checklist

- [x] Make the change and see the checks pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review T14: A third SaveModel would be sent to the RetroArch planner

`C/sync/EmulatorSync.kt:181,338,599-603` test `!= Plain`, then Melon or else RetroArch. `C/definitions/EmulatorDefinition.kt:208` likewise treats a null or new naming as Dolphin's. Use exhaustive `when`s.

### Type design review T15: GameRecord's sync base allows contradictions

`C/backup/SyncRecords.kt:53,62,73`: contentHash, slot and pulledSaveId are independent nullables, plus alpha.1's in-band text (`C/sync/TwoWayPlanner.kt:173-185`). Every writer must keep them consistent by hand, and today they do. A sealed `SyncedBase` (Hash or RommId, with its slot) would hold it; move the alpha.1 text into the store upgrade.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SaveModel.Grouped and exhaustive whens make the compiler ask where a new save model or settings naming belongs. SyncedBase is the save both sides last had, and syncedWith is the only way a record's hash, RomM ID, slot and time change. The stored fields stay as they are, so no file needs converting; alpha.1's text for a RomM ID is read once, by the store's upgrade.
