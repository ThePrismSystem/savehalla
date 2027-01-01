---
# savehalla-wxyq
title: Fix what the Thor test of alpha.13 found
status: completed
type: bug
priority: high
created_at: 2027-01-01T02:51:24Z
updated_at: 2027-01-01T02:51:24Z
parent: savehalla-wfo5
---

Found with a test build of alpha.13 on the Thor, with Mario Kart 8 Deluxe and Kirby in Eden Duo, Banana Native, Peanuts Native and Asterwake.

- [x] An emulator that closed but whose process Android keeps counts as open, so copies, restores and downloads wait
- [x] That process goes on with the save it read before, and would overwrite a copied one. The helper ends it before a write
- [x] The close of such an emulator is never reported, so a kept save isn't shared until the next check
- [x] The question about different saves chose a copy as the newest, by the time of the copy
- [x] Older saves and the panel left out the saves in RomM from the other emulators of a game kept the same
- [x] A backup from another of those emulators couldn't be restored
- [x] The page closed, or the list moved to another game, when the emulators of a game got one row
- [x] The page offered to replace an identical save, and showed the old date of a copied one
- [x] The Status screen said "Uploading 6 games" during a check

## Summary of Changes

OpenApps tells open emulators from leftover processes, and the helper ends those before SaveHalla writes. A new ENDED event reports such a close. A shared save keeps the time it was played. Older saves asks for the slots of all emulators of a game kept the same, and restores a backup to the emulator it is from.
