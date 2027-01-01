---
# savehalla-tr52
title: Shared folders, missing SD cards and settings
status: completed
type: bug
priority: normal
created_at: 2027-01-01T22:20:17Z
updated_at: 2027-01-01T22:36:01Z
parent: savehalla-yugg
---

- [x] 4: two emulators with one memory card folder
- [x] 5: the first run of a grouped emulator does not know its shared folders
- [x] 9: Joey64 and SeedlessDS without their SD card
- [x] 10: Eden and Lemon with a new, empty save folder
- [x] 32: a put-back is dropped after the SD card was out
- [x] 33: PokeDaisy 3DS without its SD card
- [x] 34: N64 games that cannot be read
- [x] 36: only the first note is shown
- [x] 40: Pocket Native with one game in two places
- [x] 41: damaged ARMSX2 settings
- [x] Cleanup 1, 5, 6 and 7

## Summary of Changes

A run notes all folders that it will use before it reads a save, also those that a setting moved. If some are new, it
stops and starts again with their locks. Save folders on an SD card that is out stop the run or leave the game waiting,
with a note. Pocket Native games on two volumes are left alone, as a setting that SaveHalla does not read says which
one counts. One function answers whether an SD card is in, and one reads the settings of an emulator.
