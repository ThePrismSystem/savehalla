---
# savehalla-9j58
title: A failed restore can delete DuckStation's shared memory card
status: completed
type: bug
priority: high
tags:
    - pr-1
created_at: 2026-12-30T08:11:23Z
updated_at: 2026-12-30T08:28:07Z
parent: savehalla-0fw8
---

A game can have its own card path in DuckStation. The restore uses the paths of the game, but the put-back uses the paths of the emulator. The same name then points to the shared card, and the put-back removes it.

## Correction

Use the paths of the game for the put-back. Never remove a file that existed before the write.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

SaveHalla notes the real path of a file that a game's own settings move. It also checks on the device if the file existed, and no longer relies on the list that sigil gets.
