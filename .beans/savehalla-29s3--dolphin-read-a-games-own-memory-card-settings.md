---
# savehalla-29s3
title: 'Dolphin: read a game''s own memory card settings'
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:34:22Z
parent: savehalla-2asv
---

A game's GameSettings/<game ID>.ini can override SlotA and MemcardAPath, since Dolphin saves every Main setting per game (IsSettingSaveable).

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

Per-game options: EmulatorDefinition.gameSettings names GameSettings, and gameOptions reads <first letter>.ini, <first three>.ini and <ID>.ini in Dolphin's order; EmulatorRun.optionsFor gives each collect and pull its game's SlotA. A game's own MemcardAPath isn't followed (ruling). Tests: DefinitionFixturesTest.dolphinGameSettingsMoveItsCard, EmulatorSyncTest.aGamesOwnSettingsChangeItsOptions.
