---
# savehalla-u7k2
title: 'Dolphin: follow a game''s own memory card file'
status: completed
type: bug
priority: low
created_at: 2026-12-24T22:33:25Z
updated_at: 2026-12-31T19:36:52Z
parent: savehalla-13q6
---

A game's own `GameSettings/<game ID>.ini` can set `[Core] MemcardAPath`, since Dolphin saves every Main setting per game (IsSettingSaveable). SaveHalla follows a game's own `SlotA` but not its card file, so a game given its own card file by hand doesn't get that card backed up. Dolphin's Android per-game settings don't offer a card path, so this only happens when someone edits the file.

How it could work: PR 5 added per-game redirects (`GameSettingsFiles.moves`, `EmulatorRun.redirectsFor`). A game's `MemcardAPath` would go through the same region naming `DolphinCards.card` applies to the global one, giving that game's `GC/MemoryCardA.<region>.raw` redirects. A card file outside the GC folder also has to be listed so the game is matched to it, as `gameMovedFiles` does for DuckStation.

Found by: the PR 5 ruling on Dolphin's per-game card settings.

## Checklist

- [x] Confirm the setting in the emulator's source and cite it in the definition's sources
- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Summary of Changes

A game's own [Core] MemcardAPath now replaces slot A's card for that game, and the scan lists that card.
