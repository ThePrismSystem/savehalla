---
# savehalla-1r2y
title: A failed write leaves a part file that counts as a save
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-25T19:30:09Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Delete the part file when a write fails and leave part files out of every walk.

PR 1: Answers, restores and writes under a running game. Found by: Core code review, Test coverage review (core:S3, tests:T10).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S3

- S3. `sync/LocalRootAccess.kt:60-79`: a failed write leaves `<name>.savehalla-part` behind on shared storage. Nothing removes it, and `SaveLocator` and the listing treat it as a save file, so it can end up in a zip unit. Delete it on failure and leave the suffix out of walks. Confirmed for the leftover, plausible for the upload.

### Test coverage review T10: Leftover `.savehalla-part` files count as saves (bug + gap)

`core/sync/LocalRootAccess.kt:59-77`, `core/files/FolderWalk.kt`, `core/backup/SaveLocator.kt`
The local write doesn't remove its part when it fails, as on a full card. The helper's does (tested), but not if the helper is killed. Neither the walk nor the locator skips the suffix, so a part in a folder-type save is listed as one of the game's files and handed to sigil.
Add: a failed `LocalRootAccess.write` leaves no part; a stale part is left out of the snapshot.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A failed local write deletes its part file, and walks leave part files out.
