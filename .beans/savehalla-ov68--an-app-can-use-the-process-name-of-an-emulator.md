---
# savehalla-ov68
title: An app can use the process name of an emulator
status: completed
type: bug
priority: low
tags:
    - pr-4
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:38:32Z
parent: savehalla-o3hw
---

The helper identifies an emulator by the name of its process. Another app can use the same name, and syncs then wait.

## Correction

Check the user ID of the process too.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

A process counts as an emulator only if its user ID is that of the emulator's package. This applies to the lines of the event log and to /proc.
