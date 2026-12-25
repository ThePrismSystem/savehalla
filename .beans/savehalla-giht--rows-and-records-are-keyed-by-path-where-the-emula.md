---
# savehalla-giht
title: Rows and records are keyed by path where the emulator matters
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:55Z
parent: savehalla-u6vv
---

One key type for package and path in records, conflicts, status rows and noCore.

PR 2: Use all of what sigil reports. Found by: Type design review (types:T7, types:T17).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review T7: Bare game paths used where the key must be package and path

- `A/ui/versions/VersionsViewModel.kt:118-123`: takes the first record for the path. With two emulators on one file, a version is restored into whichever package comes first. The player can't tell which: the emulator is only named if it's running.
- `A/ui/status/StatusViewModel.kt:96-98,143,203-208`: `details` and `pkgs` are keyed by path though each StatusRow has a package key. "Upload now" and the focus panel can act on or describe the other emulator.
- `C/status/StatusRows.kt:58-62,173-177`: `uploading` and `waiting` are keyed by path, so both emulators' rows show Uploading or Waiting. `:136` names a conflict's emulator by path although `Conflict.pkg` is known.
- `C/backup/SyncRecords.kt:29` with `C/sync/EmulatorSync.kt:455`: `noCore` is a global set of paths; the last of two RetroArch packages to run overwrites the other's answer.
- Fix: a `GameKey(pkg, path)` value type, serialized in today's `pkg:path` form, in records, conflicts, SyncActivity, FocusDetails, StatusRow and noCore. Give StatusRow a non-null package where one is known.

### Type design review T17: Conflict keys join path and slot with `#`

`C/sync/Conflicts.kt:71`, `C/backup/SyncRecords.kt:108`: a folder game named `X#2` and slot 2 of `X` share a key, and the alpha.1 upgrade cuts paths at the first `#`, so `Game #1.iso` loses its answer. Rare. `GameKey` plus a slot field solves it.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

GameKey and ConflictKey replace joined strings in the records, conflicts, status rows, activity and noCore. Old records are read and moved over.
