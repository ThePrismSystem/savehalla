---
# savehalla-glpp
title: Status does not count RetroArch games without a known core
status: completed
type: bug
priority: normal
tags:
    - pr-6
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:59:51Z
parent: savehalla-lupp
---

Status can show that each save is in RomM although these games are left out.

## Correction

Count them as left out.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The Status screen counts the games of watched packages without a known core as not backed up.
