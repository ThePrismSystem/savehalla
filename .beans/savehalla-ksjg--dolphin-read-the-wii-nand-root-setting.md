---
# savehalla-ksjg
title: 'Dolphin: read the Wii NAND Root setting'
status: completed
type: bug
priority: high
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:34:22Z
parent: savehalla-2asv
---

Dolphin's Android settings have a Wii NAND Root picker (NANDRootPath, SettingsFragmentPresenter around line 750). Wii saves then live under the picked folder.

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

Dolphin's definition moves Wii to [General] NANDRootPath in {root}/Config/Dolphin.ini (redirectsFor now resolves {root}). Test: DefinitionFixturesTest.dolphinReadsTheWiiNandRoot, SaveFoldersTest.dolphinsSettingsAreReadInItsSaveRoot.
