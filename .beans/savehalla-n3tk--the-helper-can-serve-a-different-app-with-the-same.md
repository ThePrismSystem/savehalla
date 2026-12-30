---
# savehalla-n3tk
title: The helper can serve a different app with the same package name
status: completed
type: bug
priority: low
tags:
    - pr-4
created_at: 2026-12-30T08:11:25Z
updated_at: 2026-12-30T09:38:33Z
parent: savehalla-o3hw
---

If another app is installed with SaveHalla's package name within one minute of removal, the helper follows the new user ID.

## Correction

Stop the helper when the user ID changes.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The helper stops when the user ID of the SaveHalla package changes.
