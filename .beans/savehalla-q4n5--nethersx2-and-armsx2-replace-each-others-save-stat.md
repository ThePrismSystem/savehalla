---
# savehalla-q4n5
title: NetherSX2 and ARMSX2 replace each other's save states
status: completed
type: bug
priority: normal
tags:
    - pr-2
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T08:48:02Z
parent: savehalla-pwiz
---

Both use the same state names. One can get a state that it cannot load.

## Correction

Record which emulator made each state, and restore only its own.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

RomM keeps the name of the emulator with each Dolphin and PlayStation 2 state, in the field for the core. A package gets only the states of its own emulator.
