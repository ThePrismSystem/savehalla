---
# savehalla-rdbg
title: 'RetroArch: games in a .7z aren''t scanned'
status: completed
type: feature
priority: normal
created_at: 2026-12-26T01:32:48Z
updated_at: 2026-12-26T01:42:39Z
parent: savehalla-c0fr
---

RetroArch opens cartridge games from a .7z, and SaveHalla skips them.

## Checklist

- [x] Check how RomM hashes a .7z
- [x] Write tests that fail because of this
- [x] Read a .7z that holds one cartridge game, with limits on size and memory
- [x] Add a fuzz target
- [x] Update docs/emulators.md and CHANGELOG.md

## Summary of Changes

A .7z with one cartridge game in it is scanned like a .zip: identified and hashed by the game inside, which is how RomM 5.5.2 hashes it too. Apache Commons Compress and XZ for Java read it, with a limit of 72 MB of memory. Damaged files are left out instead of stopping the scan, and GameArchiveFuzzer checks that. Not read: a 7z with a password, one that uses PPMd (RetroArch can't open those either) or BCJ2, and discs.
