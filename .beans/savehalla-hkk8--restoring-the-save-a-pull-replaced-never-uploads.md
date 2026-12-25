---
# savehalla-hkk8
title: Restoring the save a pull replaced never uploads
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:55Z
parent: savehalla-u6vv
---

Handle sigil's restoreAgain and store the state it returns for an unfinished restore.

PR 2: Use all of what sigil reports. Found by: Core code review, Type design review (core:I3, types:T2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review I3: Restoring the version a pull replaced reports success but never uploads

Reproduced in sigil; SaveHalla's side traced.

- `sync/PullRunner.kt:92-105` leaves sigil's state alone so "the next sync finds the save changed". But after a pull that state records "restored R, replacing L". When a later collect finds L again, sigil returns `changed = false, restore_again = true`.
- `app/sigil/SigilSaveCollector.kt` ignores `restoreAgain`, `sync/TwoWaySync.kt:185` doesn't force the upload because the snapshot did change, and `backup/BackupRunner.kt:272-275` calls `keep()`. The snapshot is updated, `contentHash` stays R, and later runs decide NOTHING.
- Scenario: two-way sync brings RomM's save R down; the player prefers their earlier one and restores L from Older versions. The screen says it's restored, but RomM and the other devices stay on R until the save changes again. This is the most natural use of Restore.
- Reproduced: collect L, restore R, restore L with the state from R's restore, collect gives `"changed":false,"restore_again":true`.
- Fix: have `restoreVersion` mark the record (for example clear `contentHash`, set a `forceUpload` flag) and put it in `plan.force`.

### Type design review T2: The sigil adapter drops `restoreAgain` and `SigilException.state`

- `A/sigil/SigilSaveCollector.kt:59-66`, `A/sigil/SigilSaveRestorer.kt:42-47`; types at `C/backup/SaveCollector.kt:70-102`, `C/sync/SaveRestorer.kt:20-39`; use at `C/backup/BackupRunner.kt:271-276`
- a) Sigil sets `restoreAgain = true` with `changed = false` when the disk holds the save the last restore replaced (`S/src/sync.c`, `finish`). `CollectResult.Collected` can't say this, so the runner calls `keep()` and records the files as unchanged.
  - Reachable: two-way pulls N over O, then the player restores O from the Versions screen. `restoreVersion` promises the next sync uploads it (`C/sync/PullRunner.kt:92-96`). Sigil sees O, answers restoreAgain, and O is recorded as synced without being uploaded.
- b) On IO after a partial restore, sigil returns a `state` marking the restore unfinished, and its docs say to store it. `Refused` has no field for it. RootFileAccess has no rename support, so sigil writes files in place one by one and partial restores are real when the helper dies. If the game had no local save, `kept` is null and nothing is put back (`PullRunner.kt:249`): the partial files stay and look like the player's own save. The next run raises a conflict in two-way, or uploads them in backup-only after a version restore.
- Fix: replace `changed: Boolean` with a sealed or enum outcome (Changed, Unchanged, RestoreOverwritten) and handle the third explicitly: upload after a version restore, otherwise pull again. Add `state: ByteArray?` to an IO variant of `Refused` and store it.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Collected says whether a save is changed, unchanged or a restore that came undone. A version the player restored goes up on the next sync, and sigil's state from a restore that stopped partway is kept.
