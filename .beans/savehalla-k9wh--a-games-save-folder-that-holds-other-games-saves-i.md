---
# savehalla-k9wh
title: A game's save folder that holds other games' saves is synced as one save
status: completed
type: bug
priority: critical
created_at: 2026-12-31T02:49:00Z
updated_at: 2026-12-31T03:08:11Z
parent: savehalla-pkrb
---

In Asterwake and Banana Native, folder_save_<title id> can name a folder that also holds the saves of other games. SaveHalla then takes all of them for one save. It uploads them together and, on a download, writes and removes files of other games.

## Summary of Changes

SaveHalla leaves a game alone when its save folder also holds other games' saves, or when two games have the same folder. Status names the folder. A save inside another game's folder no longer counts as the game's, and a save from RomM that holds other games' saves is refused.

A folder that also holds another emulator's saves or the game files counts as shared, and so does one named for another game. Games says why the save stays. An interrupted restore of a mixed copy is not put back, and such a copy cannot be restored.
