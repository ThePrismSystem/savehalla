---
# savehalla-1js4
title: Restoring a safety copy can remove a card that has other saves
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:28:10Z
parent: savehalla-0fw8
---

SaveHalla removes the files of the game that are not in the safety copy. One of these can be a memory card with saves of games that are not in RomM.

## Correction

Never remove a memory card or a shared volume.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

A safety copy restore removes only files whose path names the game. Memory cards and shared volumes stay.
