---
# savehalla-m5fy
title: Use RomM's game ID when the file's ID can't be read
status: completed
type: bug
priority: normal
created_at: 2026-12-31T02:49:01Z
updated_at: 2026-12-31T03:17:30Z
parent: savehalla-pkrb
---

13 Sentinels, Animal Crossing and Resident Evil Revelations in Eden, and Bayonetta 2 in Cemu, match by name but their saves are left out, because the file gives no title ID.

## Summary of Changes

A Switch or Wii U file without a readable ID gets the ID of the one RomM game with its title and region, also when the save is only in RomM. Such a game is no longer said to be unreadable.
