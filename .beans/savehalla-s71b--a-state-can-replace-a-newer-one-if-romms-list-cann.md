---
# savehalla-s71b
title: A state can replace a newer one if RomM's list cannot be read
status: completed
type: bug
priority: low
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:48:02Z
parent: savehalla-pwiz
---

SaveHalla then does a backup without a comparison. RomM protects saves from this, but not states.

## Correction

Leave states out of that backup.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

Save states wait when RomM does not list its saves. The message tells the player.
