---
# savehalla-gxcp
title: Saves of GameCube games in .ciso files are never backed up
status: completed
type: bug
priority: high
created_at: 2026-12-30T18:12:08Z
updated_at: 2026-12-30T18:57:05Z
parent: savehalla-oj4d
---

The Dolphin definition accepts .ciso for GameCube. Sigil 2.0.0 does not support .ciso for GameCube, only for PSP and PS2. It returns the first four bytes of the file, 'CISO', as the game ID. The real ID (for example GRSE) is at offset 0x8000, after the CISO header. All ten GameCube games on the Thor got the ID 'CISO'. A save with the name AF-GRSE-SC2TESTSAVE.gci was not uploaded, and SaveHalla showed no message.

Wii games in .wbfs files got the correct IDs.

The same cause gives a wrong platform to .iso files of other systems. The GameCube reader accepts four letters at the start of the file as the ID, and SaveHalla tries GameCube before Dreamcast, Saturn and Sega CD. Test discs of these three systems start with 'SEGA', and all of them became GameCube games with the ID 'SEGA'. A real GameCube disc has the bytes C2 33 9F 3D at offset 0x1C.

## Tasks

- [x] Read the ID of a GameCube .ciso file at offset 0x8000 in SaveHalla
- [x] Accept a GameCube ID only if the disc has the GameCube bytes at offset 0x1C, and read the stored wrong IDs again
- [x] Check .ciso files of Wii games
- [x] Tell the player when an emulator has saves that no game in the library owns
- [x] Unit tests with a small .ciso file

## Summary of changes

SaveHalla reads the header of a .ciso disc itself (library/DiscHeaders.kt), for GameCube and for Wii with the save folder from the ticket. A GameCube ID from the start of a file counts only if the disc has the GameCube bytes. The reader has a new version, so the stored IDs are read again. If a save has the ID of a RomM game but no file has it, the Emulators screen gives the name of the game.
