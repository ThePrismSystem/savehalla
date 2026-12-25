---
# savehalla-93ip
title: Unreadable game folders and files drop games from the library
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Keep earlier entries for what couldn't be read and scan again soon.

PR 3: Say what isn't backed up. Found by: Silent failure review (silent:I5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I5: Unreadable game files, subfolders and settings drop games from the library

- `core/library/LibraryScanner.kt:46,57-60,75-86,152-157`, `core/sync/EmulatorSync.kt:530`, `core/sync/EmulatorFolders.kt:42-55`
- Only a top-level folder that can't be listed is put in `unavailable` and keeps its games. `walkTopDown()` has no `onFail`, so an unreadable subfolder is skipped, and a new or changed file that throws is left out. `unavailable` stays empty, so `libraryMs` is set and the next scan is a day away. Those games leave the library, so their saves aren't looked for and nothing is shown.
- `noteFolders` uses `.orEmpty()`: a missing or malformed settings file stores an empty folder list and forces a rescan without those folders, with the same result until the next good sync.
- Confirmed.
- Fix: report subfolders through `onFail`, keep the previous entries for paths that failed, and don't advance `libraryMs` after any failure. Keep the old `emulatorFolders` when a source could not be read or parsed.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The scan names every folder and file it couldn't read and keeps their games, and runs again at the next sync. Android/data and Android/obb don't count. Game folders from an emulator's settings stay while a settings file can't be read.
