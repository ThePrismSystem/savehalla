---
# savehalla-ed27
title: 'Dolphin: read card and GCI folder paths set in Dolphin.ini, and the old dolphin-emu folder'
status: completed
type: bug
priority: low
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:34:22Z
parent: savehalla-2asv
---

MemcardAPath and GCIFolderAPathOverride can only be set by editing Dolphin.ini. Old installs may still keep their user folder at /sdcard/dolphin-emu.

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

DolphinCards turns [Core] MemcardAPath, GCIFolderAPath and GCIFolderAPathOverride into region redirects (custom card .<region> before the extension, GCI folder /<region> with JPN for Japan, override as it is); redirects can now point at a file. The old {shared}/dolphin-emu is a save root candidate, used while Dolphin's own folder is empty (skipEmptyRoots). Tests: DefinitionFixturesTest.dolphinIniMovesCardsAndGciFolders, dolphinFallsBackToItsOldFolderOnlyWhenItsOwnIsEmpty, EmulatorSyncTest.anEmptyFirstRootIsPassedOverWhenTheEmulatorDoes, RedirectedRootAccessTest.aMovedFileStandsInForTheFile.
