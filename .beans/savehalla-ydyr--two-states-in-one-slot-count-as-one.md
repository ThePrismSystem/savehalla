---
# savehalla-ydyr
title: Two states in one slot count as one
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:56Z
parent: savehalla-u6vv
---

Know a state by its file name, not its slot number.

PR 2: Use all of what sigil reports. Found by: Type design review (types:T5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review T5: A save state is identified by slot number, but its identity is its file name

- `C/definitions/StateRule.kt:28-50`; `C/backup/BackupPlanner.kt:104-115`; `C/sync/TwoWayPlanner.kt:111-118,147`; `C/backup/SyncRecords.kt:55,64`
- The patterns for PCSX2 (`serial (CRC).slot.p2s`) and PPSSPP (`id_version_slot.ppst`) match any CRC or version, but only `slot: Int` survives. RomM keeps one state per file name (`C/romm/RommModels.kt:105`).
- Two local files with the same slot and different CRC or version collapse in `toMap()`. The loser is never backed up and nothing says so.
- Two-way: `path = local[slot] ?: remote...` keeps the local name. RomM's `(BBBBBBBB).01.p2s` is written over the local `(AAAAAAAA).01.p2s`, so a state for one game version lands under another's name. A safety copy is made.
- Fix: a `StateKey` holding the rule's folder and file name (slot only for display) in BackupPlan, StateDecision and GameRecord. Migrate Int-keyed hashes by resolving them from `snapshot`.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Save states are planned, recorded and pulled by their file path, with the slot kept for display. Records by slot move to the files they were about.
