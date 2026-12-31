---
# savehalla-m5s6
title: Back up Dreamcast, Sega CD and Saturn saves from a shared card
status: completed
type: feature
priority: normal
created_at: 2026-12-30T17:35:30Z
updated_at: 2026-12-31T19:36:52Z
parent: savehalla-13q6
---

In RetroArch, a save on a shared card of these systems does not name its game. SaveHalla backs up only the saves that sigil's table knows. Sigil 2.0.0 can also assign the other saves, but SaveHalla does not use this yet.

- `unowned_changed` in a collect result counts the names at the front of `unowned` that are new or changed since the last collect.
- `claimed` in a collect request gives those names to a game. Sigil's state then remembers the owner, and the save goes in that game's unit.
- RetroArch's history names the game that was played last.

Source: argosy-sigil 2.0.0 docs/sync.md, Unclaimed saves.

## Tasks

- [-] After RetroArch closes, claim the changed saves for the game that was played, if the session had one game (not done: the history keeps each game once, so it cannot prove that a session had one game)
- [x] Ask the player which game a save is from in all other cases, with the save's name
- [x] Let the player change a wrong answer
- [x] Tests with real sigil on a card with two unknown saves
- [x] Update docs/emulators.md, the README and the message on the Games screen

## Results of the test on the Thor (2026-12-30, alpha.4)

Small test discs in .chd files and test cards were used, because the cores do not start a disc with no game.

- Saturn (Beetle Saturn, default options): each game has its own file. SaveHalla backed it up.
- Dreamcast (Flycast) and Sega CD (Genesis Plus GX), default options: one shared card. SaveHalla uploaded nothing, showed the names of the saves, and told the player to choose one card for each game.
- Dreamcast with reicast_per_content_vmus = VMU A1, and Sega CD with genesis_plus_gx_system_bram = per game: SaveHalla backed up both cards, and put newer saves from RomM on the device. All files were identical.

Thus one card for each game is the reliable way at this time. After the change to one card for each game, a game with no card of its own keeps the old message about the shared card.

- [x] Remove the message about the shared card when the core uses one card for each game

## Summary of Changes

SaveHalla asks which game each unknown save on a shared card is from, with the last played game first. It remembers the answer, and the player can change it. It does not guess from the history, because a wrong guess puts a save in the backup of a different game. Games with no save on the card are not listed.
