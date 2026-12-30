---
# savehalla-b3sj
title: Add support for Flycast (Dreamcast)
status: todo
type: feature
created_at: 2026-12-30T17:35:30Z
updated_at: 2026-12-30T17:35:30Z
parent: savehalla-c0fr
---

Add an emulator definition for the standalone Flycast app.

- Package: `com.flycast.emulator` (check it in the source)
- Sigil 2.0.0 has a layout for it, `flycast_standalone`. Its save root is the VMU folder.
- Since version 2.7, Flycast keeps one memory card for each game by default (`PerGameVmu` in the `[config]` section of `emu.cfg`). Up to 2.6, the default is one shared card. Sigil must get the value from `emu.cfg`, or `no` for version 2.6 or older when the file does not name it.
- Source: argosy-sigil 2.0.0 docs/platforms/dreamcast.md

## Tasks

- [ ] Find the package, the save, state and game folders, and `emu.cfg` in Flycast's source
- [ ] Definition with sources, and a section in docs/emulators.md
- [ ] Send `PerGameVmu` to sigil
- [ ] Fixture and a DefinitionFixturesTest case
- [ ] README table and changelog line
- [ ] Test on the Thor
