---
# savehalla-muhf
title: A cut-short listing is ignored outside the main walk
status: completed
type: bug
priority: low
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Treat it as the main walk does.

PR 3: Say what isn't backed up. Found by: Silent failure review (silent:M7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M7

- **M7. A cut-short listing is ignored outside the main walk.** `core/sync/EmulatorSync.kt:238-246`, `core/sync/Redirects.kt:120,143`, `core/sync/EmulatorFolders.kt:74`, `core/retroarch/RetroArchPlanner.kt:77,103` use the entries without `truncated`, so a game's own card setting, a core override or an installed game can be missed. Confirmed. Fix: treat truncated as the main snapshot does.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

WalkWatch notes each listing that stopped short while a run reads settings, game settings, cores and installed games. The run then says so and leaves two-way sync out, as it does for the save root. Installed games from before stay.
