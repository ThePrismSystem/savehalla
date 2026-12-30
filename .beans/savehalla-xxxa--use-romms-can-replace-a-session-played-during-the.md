---
# savehalla-xxxa
title: '"Use RomM''s" can replace a session played during the same sync'
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:28:11Z
parent: savehalla-0fw8
---

SaveHalla checks the answer against the files at the start of the sync. If the player plays and closes the game before the download ends, the restore replaces the new save.

## Correction

Compare the files again immediately before the restore. Ask again if they changed.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

Immediately before a restore, SaveHalla compares the save files with those that it decided on. If they changed, it asks the player.
