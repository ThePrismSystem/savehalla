---
# savehalla-76qg
title: '"Keep this one" at launch applies to games that the player did not start'
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:48:00Z
parent: savehalla-pwiz
---

The launch question lists each game with a newer save in RomM. "Keep this one" then sends the older save of each listed game over the newer one.

## Correction

For a game that did not change on the device, the button must only skip the question this time.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

B on the popup stores an answer only for games whose save changed on the device. For other games, the button is Not now and nothing goes to RomM.
