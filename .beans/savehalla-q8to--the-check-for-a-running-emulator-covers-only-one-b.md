---
# savehalla-q8to
title: The check for a running emulator covers only one build
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:47:05Z
parent: savehalla-6o2i
---

Two builds can share a save folder. A sync of one can write while the other is open.

## Correction

Check and lock all builds that share the folder.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

Packages with the same save folder share one lock, and count as running when one of them runs.
