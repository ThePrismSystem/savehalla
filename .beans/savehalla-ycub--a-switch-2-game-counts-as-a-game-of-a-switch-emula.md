---
# savehalla-ycub
title: A Switch 2 game counts as a game of a Switch emulator
status: completed
type: bug
priority: normal
created_at: 2026-12-31T04:56:02Z
updated_at: 2026-12-31T05:22:50Z
parent: savehalla-s2cm
---

Peanuts, Eden and Eden Duo count Switch 2 games as theirs, so Peanuts reports a wrong save folder for Ocarina of Time (0400486024DEC000), which it cannot play. Leave out games whose ID starts with 0400.

## Summary of Changes

A definition can name the start of IDs that the emulator cannot play. Eden and Peanuts Native have 0400.
