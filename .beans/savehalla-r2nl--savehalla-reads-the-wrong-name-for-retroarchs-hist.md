---
# savehalla-r2nl
title: SaveHalla reads the wrong name for RetroArch's history folder
status: completed
type: bug
priority: low
tags:
    - pr-6
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:59:51Z
parent: savehalla-lupp
---

The setting is content_history_directory.

## Correction

Read the correct setting.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

SaveHalla reads content_history_directory.
