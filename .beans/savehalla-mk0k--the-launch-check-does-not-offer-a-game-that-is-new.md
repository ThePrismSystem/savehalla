---
# savehalla-mk0k
title: The launch check does not offer a game that is new to the device
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:47:05Z
parent: savehalla-6o2i
---

SaveHalla asks RomM only about games with a known save.

## Correction

Ask RomM about each matched game of the emulator.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The launch check asks RomM which games have saves, and includes the games that this device has no save of.
