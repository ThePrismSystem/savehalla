---
# savehalla-6xq0
title: A state-only pull marks an unsynced save as synced
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T18:53:43Z
parent: savehalla-03b8
---

PR 3: Two-way sync and the launch check. Found by: Core code review (code-core 3).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review 3: After a state-only pull, an unsynced save change is recorded as the baseline

`core/sync/TwoWaySync.kt:194-215` (line 210)

`refresh()` rewrites `record.snapshot` for every game in `pulled` from a fresh scan: all its located save files plus its state files. `pulled` holds the game path when *any* save or state came down, so a game whose save was not synced has its changed save entries recorded as if synced. On the next run, `needsCollect` is false, `local` becomes the old `record.contentHash`, and the change disappears:
- If the save's upload failed with a 4xx (`recordError`, for example a 413 from a reverse proxy) and a state slot was pulled in the same run, the next run decides NOTHING, because RomM is unchanged. The new save is never uploaded until it changes again.
- If the save was CONFLICT (unanswered) and a state slot was DOWNLOAD (a common two-device case), the next run decides DOWNLOAD. `noteConflicts` then drops the conflict, and only sigil's own local-change check stops RomM's save from overwriting the device's.

Fix: track pulls per item (path plus slot or null). In `refresh`, replace only the pulled save's entries (when the save itself came down) and the pulled state files' entries, and keep the rest of the old snapshot.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Pulls are tracked as PulledItem(path, slot), slot null for the save. refresh() replaces only the pulled save's files and the pulled state slots' files in the record's snapshot (state files told apart with stateSlot) and keeps the rest. Test: TwoWaySyncTest.statePullLeavesAChangedSaveToUpload.
