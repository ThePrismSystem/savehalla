---
# savehalla-viqv
title: The first sync of WatermelonDS unpacks every DS game in the folder
status: todo
type: bug
priority: high
created_at: 2026-12-30T23:33:18Z
updated_at: 2026-12-30T23:44:42Z
parent: savehalla-oj4d
---

Found on the Thor with 0.1.0-alpha.6. WatermelonDS keeps saves in the folder of the games. After the first close of the emulator, the sync read all DS games in that folder. It fully unpacked each .7z file, at 100% of one CPU core and about 5 seconds for each file. The Status screen showed "Uploading WatermelonDS" during that time. The folder has 78 games and only one of them has a save.

Cause: SaveArea.ByName collects the names of all files in the save folder. Here this includes the games. Thus mayHold is true for each game, and SavedGames.gamesIn reads the ID of each one. A stack trace from the device shows GameShelf.identify below SavedGames.gamesIn(ByName).

The results stay in the library, so each file is read one time. Saves are not at risk.

## Tasks

- [x] Test: with saves in the folder of the games, a sync opens only the games that have a save or a state
- [x] Do not count the names of game files as names of saves
- [x] Do the same check for RetroArch with savefiles_in_content_dir
- [ ] Test on the Thor
