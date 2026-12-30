---
# savehalla-s88n
title: A renamed hack can hide the original game
status: completed
type: bug
priority: low
tags:
    - pr-6
created_at: 2026-12-30T08:11:27Z
updated_at: 2026-12-30T09:59:53Z
parent: savehalla-lupp
---

SaveHalla stops the search at the first file with the game ID. If RomM does not have that file, the original is not checked.

## Correction

Continue until a file matches a game in RomM.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The search for the game of a save continues until it finds a game that is in RomM.
