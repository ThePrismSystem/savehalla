---
# savehalla-hqo0
title: 'XenDroid: read the secondary content root'
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:52:27Z
parent: savehalla-2asv
---

The content_root_secondary setting holds content folders moved to an SD card.

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

New SaveFolders.secondaryRoots (SecondaryRoot folder/from/depth): redirectsFor walks the second root to depth and redirects each folder the main folder lacks, as XenDroid's SelectContentRoot does. New toml source format (single or double quotes). xendroid.json reads [Storage] content_root_secondary from {root}/xenia-canary.config.toml with depth 3 (<XUID>/<title id>/<type>). Test: SaveFoldersTest.xenDroidReadsTheSecondaryRoot.
