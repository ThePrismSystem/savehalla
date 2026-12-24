---
# savehalla-pui9
title: 'DuckStation: read moved memory card and state folders, custom card files and per-game cards'
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:45:53Z
parent: savehalla-2asv
---

[MemoryCards] Directory, [Folders] SaveStates, Card1Path and Card2Path in its settings, and per-game card settings in gamesettings/<serial>.ini (DuckStation layers game settings over global ones).

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

duckstation.json saveFolders.moves: memcards from [MemoryCards] Directory, savestates from [Folders] SaveStates, gamesettings from [Folders] GameSettings (relative to the save root), and memcards/shared_card_1.mcd and _2.mcd from Card1Path/Card2Path (relative to the card folder). MovedFolder.relativeTo resolves relative values. gameSettings is now GameSettingsFiles(folder, naming) with DOLPHIN and SERIAL naming; DuckStation reads gamesettings/<serial>.ini. Tests: DefinitionFixturesTest.duckStationGameSettingsMoveItsCards, EmulatorSyncTest.duckStationReadsAGamesCardTypeFromItsMovedSettingsFolder.
