---
# savehalla-36s4
title: A game added to RomM can wait a day before its saves sync
status: completed
type: bug
priority: normal
created_at: 2026-12-30T18:22:41Z
updated_at: 2026-12-30T18:58:37Z
parent: savehalla-oj4d
---

SaveHalla reads RomM's list of games again only after a day (EmulatorSync.DAY_MS). If a player adds a game to RomM, its saves do not sync until then. There is no button to read the list again, and the player gets no message about the delay.

## Tasks

- [x] Read the list again when a game with saves has no match, not more than one time in 15 minutes
- [x] Add a control to read the list and the game folders again on demand
- [x] After a player adds a game folder, scan it immediately

## Summary of changes

RomM's list is read again after 15 minutes if a game with saves is not in it. "Look for new games" in the settings reads the list and the game folders immediately, and a new game folder is scanned immediately.
