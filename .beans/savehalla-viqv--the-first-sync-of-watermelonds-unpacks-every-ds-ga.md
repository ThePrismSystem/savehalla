---
# savehalla-viqv
title: The first sync of WatermelonDS unpacks every DS game in the folder
status: completed
type: bug
priority: high
created_at: 2026-12-30T23:33:18Z
updated_at: 2026-12-31T00:55:09Z
parent: savehalla-oj4d
---

Found on the Thor with 0.1.0-alpha.6. WatermelonDS keeps saves in the folder of the games. After the first close of the emulator, the sync read all DS games in that folder. It fully unpacked each .7z file, at 100% of one CPU core and about 5 seconds for each file. The Status screen showed "Uploading WatermelonDS" during that time. The folder has 78 games and only one of them has a save.

Cause: SaveArea.ByName collects the names of all files in the save folder. Here this includes the games. Thus mayHold is true for each game, and SavedGames.gamesIn reads the ID of each one. A stack trace from the device shows GameShelf.identify below SavedGames.gamesIn(ByName).

The results stay in the library, so each file is read one time. Saves are not at risk.

## Tasks

- [x] Test: with saves in the folder of the games, a sync opens only the games that have a save or a state
- [x] Do not count the names of game files as names of saves
- [x] Do the same check for RetroArch with savefiles_in_content_dir
- [x] Test on the Thor

## Summary of Changes

PR 54 counts a file as a save only if its ending is one that a save can have. On the Thor, 0.1.0-alpha.7 opened 2 of the 78 DS games, and the first sync took 3.5 seconds.
