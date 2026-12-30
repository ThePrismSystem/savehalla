---
# savehalla-44w4
title: A launch restore can write while the emulator still has the old save
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:47:05Z
parent: savehalla-6o2i
---

The emulator can still be in memory from before. It can write its old save over the restored one.

## Correction

Do not restore if the process is not new. Keep the question for later.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The helper tells if the process ran before the start. SaveHalla then writes nothing. The newer save waits on the Status screen, and a notification tells the player to close the game.
