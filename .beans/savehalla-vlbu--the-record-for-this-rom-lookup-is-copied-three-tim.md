---
# savehalla-vlbu
title: The record for this ROM lookup is copied three times
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:47:59Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify B12).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review B12: The record-for-this-ROM lookup is copied three times

- `core/backup/BackupPlanner.kt:62`, `core/sync/TwoWayPlanner.kt:66` and `core/backup/SyncRecords.kt:55` all do `games[path]?.takeIf { it.romId == romId }`.
- **Change:** add `fun SyncRecords.recordFor(target: GameTarget)` in `SyncRecords.kt`.
- **Why:** if one copy drops the `romId` check, a game re-matched to another ROM is compared against the old ROM's hashes.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

GameRecord?.forRom(romId) in SyncRecords.kt is the one rule that a record belongs to a RomM game.
