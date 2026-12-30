---
# savehalla-o4kr
title: A path with .. after a system link gets past the path check
status: completed
type: bug
priority: low
tags:
    - pr-4
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:38:33Z
parent: savehalla-o3hw
---

The text of the path and the folder that Android opens can be different.

## Correction

Refuse each path that has a .. part.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

For a path with .. in it, SaveHalla also follows the links. If the path leads to an internal folder, only the helper can open it, and the helper refuses it.
