---
# savehalla-o06c
title: A changed save folder can send old saves up as the newest
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:47:59Z
parent: savehalla-pwiz
---

The player moves an emulator to a folder with older saves. SaveHalla compares them with the records of the old folder and sees a local change. It uploads the older saves, and other devices copy them.

## Correction

Record the save folder with each game. If the folder is different, ask the player.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

Each record has the folders that held the save. If an emulator uses a different folder, SaveHalla compares the save there with RomM and asks the player if it is different.
