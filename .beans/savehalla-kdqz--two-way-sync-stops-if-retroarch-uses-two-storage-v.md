---
# savehalla-kdqz
title: Two-way sync stops if RetroArch uses two storage volumes
status: completed
type: bug
priority: normal
tags:
    - pr-6
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:59:51Z
parent: savehalla-lupp
---

SaveHalla then tries to list /storage, which Android refuses.

## Correction

Do not list the common parent folder.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

SaveHalla no longer lists the folder that the two folders of a core have in common. A test uses a folder that cannot be listed.
