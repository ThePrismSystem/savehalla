---
# savehalla-1r3v
title: X1 BOX
status: completed
type: feature
priority: normal
created_at: 2027-01-01T06:35:09Z
updated_at: 2027-01-01T19:09:06Z
parent: savehalla-ps7n
---

PR 7. Plan: docs/superpowers/plans/2027-01-01-more-emulators.md

## Summary of Changes

Added X1 BOX. Its saves are in an 8 GB drive image, which the helper now writes in parts. SaveHalla reads the list of games from the image itself, and a safety copy before a restore has only the save of that game. Without an image, the saves are folders as in hakuX. The two apps can use the same save.
