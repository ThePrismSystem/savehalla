---
# savehalla-cqny
title: The launch check runs out of time when the device is busy
status: todo
type: bug
priority: normal
created_at: 2026-12-30T17:54:58Z
updated_at: 2026-12-30T17:54:58Z
parent: savehalla-oj4d
---

At the start of a game, SaveHalla has 2 seconds to find a newer save in RomM (LaunchCheck.BUDGET_MS). On the Thor, a backup app and the first syncs used the SD card, and the walk of the save folder did not end in time. RetroArch started with the old save. After the game closed, SaveHalla asked which save to keep, so no save was lost.

## Tasks

- [ ] Measure the walk on the Thor with no other work
- [ ] Look only in the folder of the game that starts, if it is known
- [ ] Stop SaveHalla's own long work, such as hashes, while an emulator is held
