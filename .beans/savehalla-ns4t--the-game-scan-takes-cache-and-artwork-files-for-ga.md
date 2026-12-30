---
# savehalla-ns4t
title: The game scan takes cache and artwork files for games
status: completed
type: bug
priority: normal
created_at: 2026-12-30T17:41:10Z
updated_at: 2026-12-30T18:58:37Z
parent: savehalla-oj4d
---

Found on a Thor with alpha.4. The game folder held 56,667 files. The scan listed 182 PlayStation 2 games, but only 2 are games. The others are `.gz` and `.bin` files in the cache, shader and settings folders that ARMSX3, Azahar, Peanuts and Cocoon keep in the ROM folders. Before alpha.4, game uploads sent such files to RomM.

## Tasks

- [x] Do not take a `.gz` or `.bin` file for a game from its extension alone
- [x] Check that game uploads cannot send such a file

## Summary of changes

A .bin or .gz file is a game only if it holds a disc (library/DiscImages.kt). This also removes the files that an earlier scan listed. SaveHalla still looks into all folders: a player can keep games in a folder with any name, and the scan of the 56,000 files on the Thor takes less than 8 seconds.
