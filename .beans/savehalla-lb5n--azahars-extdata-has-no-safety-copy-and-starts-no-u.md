---
# savehalla-lb5n
title: Azahar's extdata has no safety copy and starts no upload
status: completed
type: bug
priority: high
tags:
    - pr-1
created_at: 2026-12-30T08:11:23Z
updated_at: 2026-12-30T08:28:09Z
parent: savehalla-0fw8
---

A 3DS save can have a second folder, extdata, whose ID is the low title ID without its last 8 bits. SaveHalla does not match this folder to the game. A restore replaces it without a copy, and a change in it alone is not uploaded.

## Correction

Match extdata/00000000/<ID> to the game.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

SaveHalla matches extdata/00000000/<ID> to the game, so its files are copied, compared and uploaded with the save.
