---
# savehalla-pne1
title: One bad game file stops every backup, and an unreadable game folder drops its games
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T20:28:24Z
parent: savehalla-9d3c
---

PR 4: Background work, sign-in and stored state. Found by: Core code review, Silent failure review (code-core 7, silent-failures I7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review 7: One unreadable game file aborts every sync, every time

`core/library/LibraryScanner.kt:124, 132` (called from `core/sync/EmulatorSync.kt:441`)

`scan()` calls `FileHasher.hash` and `readLines()` with no error handling. A file that vanishes mid-scan, or a .cue/.m3u or ROM with an I/O error on the SD card, throws `IOException` out of `refresh()`. `withRoot` catches only `HelperGone`, so the sync worker fails with an exception and shows no notification. `libraryMs` isn't updated, so each later sync rescans and fails again: no backups for any emulator until the file is fixed. The same applies to `ensureHashes` on a library entry whose file was deleted since the last scan.
Fix: catch `IOException` per file in `scan`/`read`/`referencedBy`, skip that file (or keep its previous entry), and continue. Treat a failed late hash as "no hashes".

### Silent failure review I7: The daily library scan deletes every game under a folder it can't read

- `core/library/LibraryScanner.kt:57-68`, `core/sync/EmulatorSync.kt:439-444`
- Scenario: the scan runs while the SD card is unmounted (early after boot, card swapped) or after All-files access was revoked. `walkTopDown()` on an unreadable folder yields nothing, `scanned` drops those games, and `libraryMs = now`. For 24 h none of them is matched or backed up, and the status shows the old rows and "Every save is in RomM."
- Fix: for a folder that doesn't exist or can't be listed, keep the previous games under it, flag the folder as unavailable in the status, and don't advance `libraryMs`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

LibraryScanner skips files it can't read (read, referencedBy, readFolder) and ensureHashes returns the game unhashed. A folder that is missing or can't be listed keeps its games and goes in LibraryIndex.unavailable; EmulatorSync doesn't advance libraryMs then, and Settings shows the folder can't be read. Tests: LibraryScannerTest.unreadableFileIsSkipped, hashThatCantBeReadLeavesTheGameUnhashed, unavailableFolderKeepsItsGames; EmulatorSyncTest.unavailableGameFolderIsScannedAgainNextSync; ScreensDeviceTest.folderThatCantBeReadSaysSo.
