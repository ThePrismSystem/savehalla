---
# savehalla-aeqw
title: A new question is out of view on the Status screen
status: completed
type: bug
priority: normal
created_at: 2026-12-30T17:54:58Z
updated_at: 2026-12-30T19:20:43Z
parent: savehalla-oj4d
---

When a question arrives while the Status screen is open, the list keeps its position at 'Recent'. The section 'Needs an answer' is added above it, out of view. The headline says 'One question needs an answer', but the player sees no question. X also does nothing until a row is selected.

## Tasks

- [x] Go to the top of the list when the first question arrives
- [x] X opens the next question when no row is selected
- [x] Device test

## Summary of changes

The list goes to the top when the first question arrives. X also works while no row has the focus, for example after a tap on the navigation rail.
