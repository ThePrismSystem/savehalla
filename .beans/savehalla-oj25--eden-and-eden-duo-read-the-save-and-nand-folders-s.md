---
# savehalla-oj25
title: 'Eden and Eden Duo: read the save and NAND folders set in Eden''s settings'
status: completed
type: bug
priority: high
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:26:29Z
parent: savehalla-2asv
---

Eden's Android settings can move the save folder and the NAND folder: save_directory and nand_directory under [Data Storage] in config.ini, stored as raw paths. Saves then sit under <save folder>/user/save/. SaveHalla reads only the default folder.

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

Eden's definition moves nand to [UI] Paths\nand_directory or [Data%20Storage] nand_directory, and nand/user/save to [UI] Paths\save_directory/user/save (SaveFolders.moves, MovedFolder; SaveRootSource reads an INI key in a section, without quotes). Sources cite android_config.cpp, config.cpp, filesystem.cpp and PathUtil.kt. Test: DefinitionFixturesTest.edenReadsMovedSaveAndNandFolders (fixtures eden-moved, eden-nand-only), SaveRootSourceTest.iniKeyIsReadFromItsOwnSection.
