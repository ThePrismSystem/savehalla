---
# savehalla-s6zs
title: PSP saves are missed when the PPSSPP folder is roms/psp
status: completed
type: bug
priority: high
created_at: 2026-12-30T18:15:35Z
updated_at: 2026-12-30T18:58:37Z
parent: savehalla-oj4d
---

If the memory stick folder of PPSSPP has the name PSP, PPSSPP uses it as the PSP folder. For a folder from Android's folder picker, PPSSPP compares the full path after the colon. For the folder 'roms/psp' this is 'roms/psp', which is not 'PSP'. Thus PPSSPP writes the saves in roms/psp/PSP/SAVEDATA. SaveHalla compares only the last part of the path, 'psp', and looks in roms/psp/SAVEDATA. It finds no saves and shows no message.

A folder named roms/psp is common, because many frontends make it. The Thor in the test had it.

Sources (PPSSPP v1.19.3): Core/System.cpp GetSysDirectory, Common/File/Path.cpp GetFilename, Common/File/AndroidContentURI.cpp GetLastPart and CanNavigateUp.

## Tasks

- [x] For a document tree link, use the folder as the PSP folder only if the full path after the colon is PSP, in any case
- [x] Keep the present rule for a plain path
- [x] Apply the rule to PPSSPP and PPSSPP Duo, and correct docs/emulators.md
- [x] DefinitionFixturesTest cases for roms/psp and for PSP at the top of the card

## Summary of changes

SaveRootSource compares the full path below the volume for a folder from the file picker, and the last name for a plain path. Both PPSSPP definitions use it.
