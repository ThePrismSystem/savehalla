---
# savehalla-okba
title: SaveHalla asks about both saves when only one changed
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:48:00Z
parent: savehalla-pwiz
---

RomM refuses an upload if the newest save in the slot is new to this device. That save can be from another emulator, or the same save. SaveHalla counts each refusal as a conflict.

## Correction

Read the slot again after a refusal. Ask only if a save of the same layout is newer. Tell RomM when both saves are the same.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

After RomM refuses an upload, SaveHalla lists the slot again. If the emulator has no newer save there, the upload replaces the save of the other emulator. If it has one, the player gets the question.
