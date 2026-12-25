---
# savehalla-cuwu
title: Versions mixes emulators and can restore into the wrong one
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:55Z
parent: savehalla-u6vv
---

List only the versions the game's emulator can read, pick the emulator that last synced the game, and say why a game can't be looked at.

PR 2: Use all of what sigil reports. Found by: Core code review, Test coverage review, Type design review (types:T6, core:S8, core:S9, tests:T9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review T6: Versions offers and restores saves from other emulators' layouts

- `C/sync/Versions.kt:72-83`; `A/ui/versions/VersionsViewModel.kt:93,135-144`; `C/sync/PullRunner.kt:97-105`
- `RommSave.emulator` is a nullable String nothing checks here. Two-way filters by layout (`RemoteView.of`, `C/sync/TwoWayPlanner.kt:26-31`); `Versions.list` doesn't, and VersionRow doesn't show the emulator. In the shared `autosave` slot, a RetroArch core's save and a standalone emulator's save of one ROM are listed together, and either can be handed to the wrong layout with `overwriteLocal = true`. Whether sigil refuses or writes the unit depends on the layouts; not checked.
- Fix: filter by the run's layout in `list` (for per-core emulators, the game's core), and refuse in `restoreVersion` when `version.emulator != run.definition.layout`.

### Core code review S8

- S8. `sync/Versions.kt:72-83`: the list mixes versions made by every emulator that uses the slot, and rows don't name the emulator. Filter by layout or show it. Confirmed.

### Core code review S9

- S9. `sync/Versions.kt:48-52`: a truncated walk or an unreadable card yields no glance, and the player reads "The emulator doesn't list this game". Confirmed.

### Test coverage review T9: Real logic in VersionsViewModel is outside coverage, and part looks wrong (bug + gap)

`app/ui/versions/VersionsViewModel.kt:107-122`; `core/sync/Versions.kt` `list`
- The comment says it picks the emulator that last synced the game. The code takes the first record in the map whose path matches. With one game in two emulators, a restore can go to the other one.
- `Versions.list` doesn't filter by the save's `emulator`. In the shared slot, a RetroArch save can be offered for restore into DuckStation. What sigil does with it is untested.
Only a one-emulator end-to-end test and screen tests touch this.
Add: move `find` to core, then test two packages with records for one game, and two layouts in one slot.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The Versions list and restoreVersion go by the save's emulator layout, which records now keep. Versions picks the emulator that synced the game last, and says why a game is missing when a folder or card couldn't be read.
