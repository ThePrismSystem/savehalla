---
# savehalla-va05
title: The launch question can take a button press for another app
status: completed
type: bug
priority: low
tags:
    - pr-5
created_at: 2026-12-30T08:11:26Z
updated_at: 2026-12-30T09:47:04Z
parent: savehalla-6o2i
---

A second press of A can answer the question as soon as it opens.

## Correction

Ignore answers for a short time after the question opens.

- [x] Write a test that fails because of this
- [x] Correct it and see the test pass
- [x] Add a changelog line if a player can notice it

## Summary of Changes

The popup takes no answer for the first 700 ms after it gets the focus. A device test covers this.
