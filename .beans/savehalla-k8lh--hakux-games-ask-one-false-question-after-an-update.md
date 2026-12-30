---
# savehalla-k8lh
title: hakuX games ask one false question after an update from alpha.2
status: completed
type: bug
priority: low
tags:
    - pr-2
created_at: 2026-12-30T08:11:24Z
updated_at: 2026-12-30T08:48:01Z
parent: savehalla-pwiz
---

The name of the stored sync state changed, so the first download looks like a conflict.

## Correction

Compare the save with the record when the stored state is missing.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

If the stored sync state of a hakuX game is missing, the record tells that the save did not change.
