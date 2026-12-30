---
# savehalla-qkc0
title: One damaged card can stop the backup of an emulator
status: completed
type: bug
priority: low
tags:
    - pr-6
created_at: 2026-12-30T08:11:27Z
updated_at: 2026-12-30T09:59:52Z
parent: savehalla-lupp
---

An error when SaveHalla reads the card ends the sync.

## Correction

Record the error on the game and continue.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

An unreadable card gives an error on its game, and the other games continue.
