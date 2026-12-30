---
# savehalla-dj78
title: Another RomM account at the same address keeps the old records
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:22:19Z
parent: savehalla-p2wd
---

SaveHalla compares only the address. After a sign-in with another account, or to a rebuilt RomM, unchanged saves are not uploaded. Old game IDs can also send a save to the wrong game.

## Correction

RomM gives each account a new device ID. Clear the records if the device ID is different.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

SaveHalla keeps the last device ID that RomM gave it, also after a sign-out. If a sign-in gives a different ID, the account or the database is a different one, and SaveHalla forgets the old records, answers and catalog.
