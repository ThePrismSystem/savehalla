---
# savehalla-7s7c
title: A slow launch restore can continue after the emulator starts
status: completed
type: bug
priority: low
tags:
    - pr-1
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:28:12Z
parent: savehalla-0fw8
---

SaveHalla checks the launch hold once, before the first file. A save with many files can take longer than the time that is left.

## Correction

Check the hold before each file, and put the save back if the hold ended.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

A restore asks two times each second if it can continue. If the emulator started or the hold ended, the old save goes back.
