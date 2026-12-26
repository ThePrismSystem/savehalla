---
# savehalla-ihl0
title: Match games from their saves instead of scanning every game
status: completed
type: feature
priority: normal
created_at: 2026-12-26T05:59:22Z
updated_at: 2026-12-26T06:21:56Z
parent: savehalla-c0fr
---

The first scan reads and hashes every game up to 256 MB before any save is backed up. Start from the saves instead.

## Checklist

- [x] Check what sigil needs the game file for
- [x] Write a short design
- [x] List game files without opening them
- [x] Read a game's ID or hash only when a save on the device or in RomM needs it
- [x] Look for the games of RomM saves that match nothing yet: platform, title, size, ID, hash
- [x] Show only games with saves on the Games screen
- [x] Upload only games with saves
- [x] Update docs, strings and CHANGELOG.md

## Summary of Changes

A scan lists game files and opens only playlists, disc sheets, folder games and archive listings. Each emulator's sync starts from its saves: by file name for RetroArch and WatermelonDS, by game ID for the others, reading IDs only until every save has its game. RomM's saved games that match nothing yet are looked for by the player's answer, title, size, ID and hash. Only those games are hashed and matched.

The Games screen, the game counts and the upload of games RomM lacks cover only games with a save on the device or in RomM. A title index in the catalog keeps matching quick in a large library.

Design: docs/superpowers/specs/2026-12-26-match-from-saves-design.md
