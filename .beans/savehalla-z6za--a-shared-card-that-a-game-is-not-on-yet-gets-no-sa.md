---
# savehalla-z6za
title: A shared card that a game is not on yet gets no safety copy
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-30T08:11:23Z
updated_at: 2026-12-30T08:28:10Z
parent: savehalla-0fw8
---

The first restore of a game to a shared card rewrites the card. SaveHalla found no files of the game, so it copies nothing first. The docs promise a copy.

## Correction

Copy each existing file before a restore writes to it for the first time.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

Before a restore writes to a file for the first time, SaveHalla copies that file if the safety copy does not have it.
