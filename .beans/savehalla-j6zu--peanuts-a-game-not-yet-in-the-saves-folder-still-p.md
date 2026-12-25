---
# savehalla-j6zu
title: 'Peanuts: a game not yet in the saves folder still plays the app''s own save'
status: completed
type: bug
priority: normal
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Apply Peanuts' own rule per game.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:PN2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review PN2

- **PN2 MEDIUM** Peanuts keeps playing the app's own save while the saves folder holds none for that game (SavesFolder.pick, AppStorage.save). SaveFolders.redirects sends every game to the saves folder, so that save is missed; a pull into the saves folder then makes Peanuts play the pulled save and hides the local one. Fix: apply the same rule per game.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Peanuts' rule is applied per game: the app's own save counts while the saves folder has none for that game and the game never played from it.
