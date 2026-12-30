---
# savehalla-oeww
title: The launch question can outlast the start limit of Android 15
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:47:04Z
parent: savehalla-6o2i
---

Android 15 and later stop an app that does not start within 15 seconds. The hold is 60 seconds.

## Correction

End the hold sooner on Android 15 and later. Close the question if the emulator stops.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

On Android 15 and later, the helper holds an emulator for 13 seconds, and the popup closes 5 seconds before that. The end of the held process also ends the popup and the download. This was not tested on Android 15.
