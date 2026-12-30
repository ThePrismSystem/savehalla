---
# savehalla-pw08
title: A helper that a sync starts does not watch the emulators
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:47:03Z
parent: savehalla-6o2i
---

The sync does not send the list of emulators. Closes and launches are missed until the next check.

## Correction

Send the list each time a helper starts. Also start the helper after an app update.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

SaveHalla stores the start time of the last helper that it told what to watch. When it connects to a different one, it sends the list of emulators to watch and to hold. It also starts the helper after an update of the app.
