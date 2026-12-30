---
# savehalla-1txc
title: Safety copies are not forced to storage before the save is replaced
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-30T08:11:23Z
updated_at: 2026-12-30T08:28:08Z
parent: savehalla-0fw8
---

A power cut during a restore can leave an empty or short safety copy. SaveHalla checks only that the copy exists, so it can write that copy over the save.

## Correction

Force each copy and its list to storage first. Record the size and hash of each copy, and check them before use.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

Each safety copy, its list and its notes go to the storage before the restore writes. The list has the size and hash of each file, and SaveHalla compares them before a copy goes back.
