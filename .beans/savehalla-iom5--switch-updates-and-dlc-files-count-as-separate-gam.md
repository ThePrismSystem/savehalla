---
# savehalla-iom5
title: Switch updates and DLC files count as separate games
status: completed
type: bug
priority: normal
created_at: 2026-12-30T18:27:07Z
updated_at: 2026-12-30T18:57:05Z
parent: savehalla-oj4d
---

An update file or a DLC file of a Switch game is shown as a game of its own, with the saves of the base game. On the Thor, the files of Demon Slayer 2 gave one row for the base game, one for the update and more for the DLC. Each row asked 'Which game is this?' with 14 possible games, because the games on the test server had no title IDs. SaveHalla also hashes each of these files before the first sync.

The title ID shows the type of the file. A base game ends in 000, an update ends in 800, and the other IDs are DLC.

## Tasks

- [x] Do not list Switch update and DLC files as games
- [x] Do not hash them
- [x] Unit tests with a base game, an update and a DLC file

Game uploads also use this list. If RomM does not have an update or DLC file, SaveHalla can send it to RomM as a separate game.

- [x] Do not upload update and DLC files as games

## Summary of changes

Sigil tells a base game, an update and a DLC file apart, although it gives all three the same ID. SaveHalla now keeps this and leaves updates and DLC out of the games, the counts, the questions and the uploads.
