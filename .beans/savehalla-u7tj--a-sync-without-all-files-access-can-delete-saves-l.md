---
# savehalla-u7tj
title: A sync without All files access can delete saves later
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:38:33Z
parent: savehalla-o3hw
---

Android hides the files, so the saves look missing. SaveHalla records them as files that a restore added. When access returns, the put-back deletes them.

## Correction

Stop the sync and the library scan if access is off.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

Without All files access, each read and write in shared storage gives an error, so the sync stops and no save counts as missing. The library scan keeps the games that it knows. A test on an Android 13 emulator showed that Android lists the folders without the files of other apps.
