---
# savehalla-ok0e
title: A moved game shows as uploaded without an upload
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:22:20Z
parent: savehalla-p2wd
---

A game that moved and has a new RomM ID has no record. SaveHalla writes a new record because the save did not change.

## Correction

Upload when there is no record for the game.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

A game without a record for its RomM game is uploaded even if sigil finds that its save did not change.
