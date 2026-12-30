---
# savehalla-if2m
title: A new save made after the old one was cleared replaces RomM's
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:47:59Z
parent: savehalla-pwiz
---

The emulator's data is cleared and the player starts the game before SaveHalla can restore the save. The new save looks like a change to the old one, so it goes up as the newest.

## Correction

Record that the save was missing at launch, and ask the player. Keep a waiting question until it is answered.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

SaveHalla notes when the save of a synced game is missing, at the start of a game and at each sync. A save that the game makes after that is a conflict.
