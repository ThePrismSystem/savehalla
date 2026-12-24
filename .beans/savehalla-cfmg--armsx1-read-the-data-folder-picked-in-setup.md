---
# savehalla-cfmg
title: 'ARMSX1: read the data folder picked in setup'
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:57:22Z
parent: savehalla-2asv
blocked_by:
    - savehalla-83zh
---

Players pick a data folder in setup. Read it once the Thor look finds where it's stored.

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

armsx1.json reads systemDir from {app_data}/shared_prefs/ARMSX2.xml as saveRootFrom, falling back to {android_data}/files. Test: DefinitionFixturesTest.armsx1ReadsItsDataFolder (fixture armsx1/shared_prefs/ARMSX2.xml).
