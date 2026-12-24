---
# savehalla-ye7i
title: 'RetroArch: read core, content folder and game overrides'
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:38:30Z
parent: savehalla-2asv
---

Override files at <rgui_config_directory or config/>/<core>/<core|content folder|game>.cfg can move the save and state folders. SaveHalla reads only retroarch.cfg.

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

RetroArchConfig.parse takes retroarch.cfg and then override files, later settings winning, and reads rgui_config_directory (default <root>/config, empty means retroarch.cfg's folder). The planner lists <config folder>/<core library name>/ once per core and layers <core>.cfg, <content folder>.cfg and <game>.cfg before placing each game. Tests: EmulatorSyncGroupsTest.retroArchGameOverrideWins, retroArchContentFolderOverrideMovesItsGamesSaves, retroArchOverridesComeFromItsConfigFolderSetting.
