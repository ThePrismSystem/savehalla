# Matching games from their saves

## Problem

The first scan reads each game's ID and hashes every file up to 256 MB before any save is backed up. A
large collection takes minutes to hours, though most of its games have no save.

## What a scan does now

It lists the game folders: path, size and date. Four kinds of file are still opened, because the list needs
what's in them: playlists and disc sheets (to leave their tracks out), folder games (their marker), and
archives (the name and size of the game inside, without unpacking it).

A listed game keeps what was read from it before, as long as the file hasn't changed.

## Which games are opened

While an emulator syncs, its saves decide:

1. Saves named after the game's file (RetroArch, WatermelonDS) find their game in the list by name.
2. Saves named by ID, and saves on memory cards, find theirs among the games whose ID is known. If one is
   left over, SaveHalla reads the IDs of that system's other games until each save has its game. Games
   whose name or size fits a RomM game with that ID go first. An ID is a small read, kept from then on.
3. RomM lists the games it has saves for. For one that no local game matches, SaveHalla looks for its file by
   the player's answer, title, size, ID and then hash. The hash step is only for RomM games without an ID
   whose file size says nothing, because RomM keeps them in an archive.
4. Files with the same title as a matched game are opened too, so two versions of a game still
   compete for one RomM game as they do today.

Only the games found this way are hashed and matched, in the same order as before: answer, hash, ID, title. A
file over 256 MB is hashed only when a RomM game's file could be the same one by its size.

## What sigil needs

Sigil names a save after the game's path and ID, for a backup and a restore alike, so a save syncs only once its
game file is found. That's why step 2 ends at a file and not at the ID.

## What the player sees

- The Games screen lists games with a save on the device or in RomM.
- "Upload games RomM doesn't have" sends only those games.

## Limits

- A game whose file has no ID, a title RomM doesn't know and another size than RomM's file isn't found from a
  RomM save until it has a save on the device.
- Some Dreamcast, Saturn and Sega CD saves name no game. Every game played with that core counts as having one.
