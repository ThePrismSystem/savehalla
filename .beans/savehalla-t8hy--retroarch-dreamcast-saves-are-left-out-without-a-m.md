---
# savehalla-t8hy
title: RetroArch Dreamcast saves are left out without a message
status: completed
type: bug
priority: high
tags:
    - pr-6
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:59:50Z
parent: savehalla-lupp
---

Flycast puts all games on one memory card by default, and that card does not tell which game owns a save. SaveHalla leaves these saves out. Sega CD has the same problem for most games.

## Correction

Tell the player, name the setting that gives each game its own card, and correct the docs.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

SaveHalla reads the saves that sigil lists as unowned. The Games screen names them and tells the player to choose one memory card for each game. docs/emulators.md gives the limit. SaveHalla still cannot back up such a save.
