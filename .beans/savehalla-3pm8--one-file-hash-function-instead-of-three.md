---
# savehalla-3pm8
title: One file hash function instead of three
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:17:09Z
parent: savehalla-bgm3
---

Pulled states must hash the way backups do.

PR 7: Docs, comments and cleanup. Found by: Simplification review (simplify A8).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Simplification review A8: SHA-256 of a file is written three times, and `%02x` hex seven times

- File hashes:
  - `core/sync/LocalRootAccess.kt:38-50`
  - `core/sync/PullRunner.kt:302-313`
  - `app/helper/HelperRootAccess.kt:53-57` (same digest and hex over helper chunks)
- Hex formatting also in:
  - `SafetyCopies.kt:72-73`
  - `FileHasher.kt:37`
  - `XboxSaveUnit.kt:98`
  - `InstallId.kt:18`
- **Change:** add `FileHasher.sha256(file)` plus a shared `hex(bytes)` in `core/library/FileHasher.kt` (or a small `Hex` object). `LocalRootAccess` and `PullRunner` call it, and `HelperRootAccess` uses `hex`.
- **Why:** `PullRunner.place` records `stateHashes` with its own hash, and `BackupPlanner` compares them with `access.sha256`. If either format changes (case, encoding), every pulled state is re-uploaded on the next run.
- This also frees `PullRunner`'s function slot for A9.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

FileHasher.sha256 and FileHasher.hex; LocalRootAccess, PullRunner, HelperRootAccess, SafetyCopies and InstallId use them. XboxSaveUnit's MD5 line left as is.
