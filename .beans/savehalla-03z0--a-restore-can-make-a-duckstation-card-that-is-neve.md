---
# savehalla-03z0
title: A restore can make a DuckStation card that is never opened
status: completed
type: bug
priority: high
tags:
    - pr-6
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:59:51Z
parent: savehalla-lupp
---

SaveHalla derives the name of a new card from the file name. For names such as "(USA) (Rev 1)" DuckStation uses a different name. The unused card then hides the real one, and progress is not uploaded.

## Correction

Remove the tags after the region. If more than one card has the game, use the newest.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The name of a new card has the region and languages, but no revision or text in square brackets. A name with other tags is refused. If several cards have saves of the game, the card with the expected name is used, else the newest.
