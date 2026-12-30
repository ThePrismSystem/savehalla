---
# savehalla-m5s6
title: Back up Dreamcast, Sega CD and Saturn saves from a shared card
status: todo
type: feature
priority: normal
created_at: 2026-12-30T17:35:30Z
updated_at: 2026-12-30T18:25:26Z
parent: savehalla-c0fr
---

In RetroArch, a save on a shared card of these systems does not name its game. SaveHalla backs up only the saves that sigil's table knows. Sigil 2.0.0 can also assign the other saves, but SaveHalla does not use this yet.

- `unowned_changed` in a collect result counts the names at the front of `unowned` that are new or changed since the last collect.
- `claimed` in a collect request gives those names to a game. Sigil's state then remembers the owner, and the save goes in that game's unit.
- RetroArch's history names the game that was played last.

Source: argosy-sigil 2.0.0 docs/sync.md, Unclaimed saves.

## Tasks

- [ ] After RetroArch closes, claim the changed saves for the game that was played, if the session had one game
- [ ] Ask the player which game a save is from in all other cases, with the save's name
- [ ] Let the player change a wrong answer
- [ ] Tests for a session with one game, with two games, and for the first sync, which has no earlier collect
- [ ] Update docs/emulators.md, the README and the message on the Games screen

## Results of the test on the Thor (2026-12-30, alpha.4)

Small test discs in .chd files and test cards were used, because the cores do not start a disc with no game.

- Saturn (Beetle Saturn, default options): each game has its own file. SaveHalla backed it up.
- Dreamcast (Flycast) and Sega CD (Genesis Plus GX), default options: one shared card. SaveHalla uploaded nothing, showed the names of the saves, and told the player to choose one card for each game.
- Dreamcast with reicast_per_content_vmus = VMU A1, and Sega CD with genesis_plus_gx_system_bram = per game: SaveHalla backed up both cards, and put newer saves from RomM on the device. All files were identical.

Thus one card for each game is the reliable way at this time. After the change to one card for each game, a game with no card of its own keeps the old message about the shared card.

- [ ] Remove the message about the shared card when the core uses one card for each game
