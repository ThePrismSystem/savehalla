---
# savehalla-54sf
title: The real end of an emulator is ignored after 30 seconds in the background
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:47:04Z
parent: savehalla-6o2i
---

SaveHalla counts the emulator as closed and ignores its end. Downloads that waited for the close then wait for up to 6 hours.

## Correction

Report the emulator once more when its process ends.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

If an emulator counts as closed from the background, its last process ending counts as one more close.
