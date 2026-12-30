---
# savehalla-54th
title: Sega CD and Saturn games without a save show as failed
status: completed
type: bug
priority: normal
tags:
    - pr-6
created_at: 2026-12-30T08:11:27Z
updated_at: 2026-12-30T09:59:52Z
parent: savehalla-lupp
---

These games share one file. SaveHalla reports an error for each game that has nothing in it.

## Correction

Do not report an error for a shared file.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

A shared volume causes an error only if sigil lists unowned saves on it. An upgrade removes the wrong errors that alpha.3 stored.
