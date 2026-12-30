---
# savehalla-5ulq
title: A put-back deletes a newer save if the restore had added the file
status: completed
type: bug
priority: high
tags:
    - pr-1
created_at: 2026-12-30T08:11:23Z
updated_at: 2026-12-30T08:28:07Z
parent: savehalla-0fw8
---

The app stops while it restores a save that the device did not have. The player then plays and saves. The next sync deletes that file, because the put-back removes each file that the restore added. The safety copy has only the files that existed before the restore, so no copy stays.

## Correction

Copy the added files before the put-back removes them. Show the copy on the Versions screen.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The put-back now copies the files that the restore added before it removes them. The Versions screen lists that copy.
