---
# savehalla-cqny
title: The launch check runs out of time when the device is busy
status: completed
type: bug
priority: normal
created_at: 2026-12-30T17:54:58Z
updated_at: 2026-12-30T19:20:43Z
parent: savehalla-oj4d
---

At the start of a game, SaveHalla has 2 seconds to find a newer save in RomM (LaunchCheck.BUDGET_MS). On the Thor, a backup app and the first syncs used the SD card, and the walk of the save folder did not end in time. RetroArch started with the old save. After the game closed, SaveHalla asked which save to keep, so no save was lost.

## Tasks

- [x] Stop SaveHalla's own long work, such as hashes, while an emulator is held

## Summary of changes

Reads of large game files wait while the launch check runs, so the check has the SD card for itself (library/LongReads.kt). The Switch emulators also have almost no large files to read any more (savehalla-zczs).

Not done:

- The walk was not measured on its own. In the test, the check was in time each time that SaveHalla did no long work.
- The helper sees only that an emulator starts, not the game. So SaveHalla cannot look in the folder of one game only.
