---
# savehalla-h6nu
title: The keyboard stays open and covers the answer to the RomM address
status: completed
type: bug
priority: normal
created_at: 2026-12-30T17:41:50Z
updated_at: 2026-12-30T19:20:43Z
parent: savehalla-oj4d
---

On the Thor, the keyboard fills the screen in landscape. After GO, it stays open, so the player does not see an error or the question about http.

## Tasks

- [x] Close the keyboard when the player confirms the address (ui/setup/SignInStep.kt)
- [x] Device test

## Summary of changes

Continue and the Go key close the keyboard before SaveHalla checks the address.
