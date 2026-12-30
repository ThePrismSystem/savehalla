---
# savehalla-fznu
title: Identical save states cause questions after a new installation
status: completed
type: bug
priority: low
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:48:01Z
parent: savehalla-pwiz
---

Without a record, a state on both sides is always a conflict, although the files are the same.

## Correction

Compare the hashes and record equal states.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

SaveHalla compares the state on the device with RomM's hash before it asks. This also works for zip files.
