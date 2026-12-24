---
# savehalla-k9nj
title: 'NetherSX2 and ARMSX2: read the chosen system folder and moved card and state folders'
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:48:53Z
parent: savehalla-2asv
---

ARMSX2's systemDir preference (a SAF tree; ARMSX3 already reads the same key from ARMSX2.xml), and [Folders] MemoryCards and Savestates in PCSX2.ini.

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

pcsx2.json reads ARMSX2's systemDir (shared_prefs/ARMSX2.xml, absolute path or tree link) as saveRootFrom, falling back to {android_data}/files for NetherSX2 and an unset folder, and moves memcards and sstates from [Folders] MemoryCards and Savestates in inis/PCSX2.ini, relative to the save root. Test: DefinitionFixturesTest.armsx2ReadsItsSystemFolder (fixture armsx2).
