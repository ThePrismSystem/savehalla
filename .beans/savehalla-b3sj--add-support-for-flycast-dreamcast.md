---
# savehalla-b3sj
title: Add support for more emulators
status: completed
type: feature
priority: normal
created_at: 2026-12-30T17:35:30Z
updated_at: 2027-01-01T19:31:09Z
parent: savehalla-ps7n
---

Add a definition for each of these emulators. The notes in brackets are what is known so far. Check each one in the emulator's own source or app before you use it.

## For each emulator

1. Find its source, and the package, save, state and game folders, and settings that move saves.
2. Find out if sigil 2.0.0 has a layout for its saves. If not, decide if SaveHalla can copy the save as it is.
3. Write the definition with sources, its section in docs/emulators.md, a fixture and a DefinitionFixturesTest case.
4. Add it to the README table and the changelog, and test it on the Thor.

Most of these are probably forks. If a fork keeps its saves in the same way as an emulator that SaveHalla has, it can be a package of that definition.

## Emulators

- [x] Flycast (Dreamcast, see below)
- [x] Citra MMJ (3DS, compare with Azahar)
- [x] EmuCoreX
- [x] Fractal (Wii U, compare with Cemu)
- [x] Lemuroid (more than one system, uses libretro cores)
- [x] Pokedaisy
- [x] melonDS (DS, not the same app as WatermelonDS, but possibly the same folders)
- [x] SeedlessDS
- [x] xbox-mali (compare with hakuX)
- [x] ctrnative (native ports of 3DS games)
- [x] Valhall Native (possibly a fork of Peanuts Native)
- [x] Vita Native
- [x] Alpine (recompiled Switch 2 games)
- [x] Citron Neo (compare with Eden)
- [x] Gopher64 (Nintendo 64)
- [x] joey64
- [x] Lemon
- [x] nethersx2-turnip (PS2, compare with NetherSX2)
- [x] PICO-8 Android (one app can hold many games. Find out if RomM and sigil have the system)
- [x] Play! (PS2)
- [x] RPCSX
- [x] ScummVM (saves are for each game target, not for each game file)
- [x] X1 BOX (compare with hakuX)
- [x] X360 Mobile (compare with XenDroid)
- [x] WiiDS (native ports)
- [x] 3comp (native ports)
- [x] Pocket Native (native ports)

The apps for native ports and recompiled games (ctrnative, Valhall Native, Vita Native, Alpine, WiiDS, 3comp and Pocket Native) probably work like Peanuts Native and Banana Native: one app that holds many games. Compare them with those two definitions first.

## Nightly versions

SaveHalla must also support the nightly versions of each emulator that it has now.

- [x] For each definition, look in the emulator's build files for the package names of its nightly, beta and debug versions. A version with the same package name works already.
- [x] Add the other package names, each with its own name in `names`, for example "Dolphin Nightly"
- [x] Find out if a nightly version changes the save layout or the state format. If it does, use `stateMakers` to keep its states apart.
- [x] List the packages in docs/emulators.md

## Make it easy to add emulators (design first)

Do this before the list above, because it makes each fork much less work.

What a definition can do now: `packages` holds more than one app, `names` gives each its name, and `stateMakers` tells apart emulators that cannot load each other's states. Paths use `{package}`, `{app_data}` and `{android_data}`, so they follow the package. Thus a fork with the same setup is a new line in `packages` today. But the sources, the nightly versions and small differences have no place of their own.

Ideas to compare:

1. Aliases: a small file for a fork, such as `{ "id": "nethersx2-turnip", "sameAs": "pcsx2", "packages": [...], "name": "...", "sources": [...] }`. It takes everything else from the definition that it names. This is probably the best start.
2. Aliases with changes: the same, but the file can also replace single fields, such as the save root or the layout. The loader joins the two and checks the result as a full definition.
3. Families: a base definition for each engine (Dolphin, yuzu, Citra, PCSX2, xemu, xenia, libretro) that no player sees, and one file for each app.
4. Find forks on the device: if an app that SaveHalla does not know has the files of an emulator that it knows, offer to treat it as that emulator. A wrong guess could mix up saves, so the player must confirm it, and it must begin with backup only.
5. Definitions apart from the app: signed definition files that SaveHalla can download, so that a new fork does not need a new release. The root helper trusts package names and folders from the definitions, so this needs a security review.

Questions to answer in the design:

- How does SaveHalla prove that a fork is the same? A checklist for each fork: save root, layout, settings file and keys, state names, and state compatibility, each with a source.
- Which tests does an alias need? One test can check that every alias resolves, that no two definitions have the same package, and that the paths follow the package.
- Do an emulator and its fork share a RomM slot, or does each have its own?
- Can other people add an alias with one small pull request? Write the steps in CONTRIBUTING.md.

- [x] Write the design and get the user's approval
- [x] Build it, and change the forks that are in `packages` now

## Flycast

- Package: `com.flycast.emulator` (check it in the source)
- Sigil 2.0.0 has a layout for it, `flycast_standalone`. Its save root is the VMU folder.
- Since version 2.7, Flycast keeps one memory card for each game by default (`PerGameVmu` in the `[config]` section of emu.cfg). Up to 2.6, the default is one shared card. Sigil must get the value from emu.cfg, or `no` for version 2.6 or older when the file does not name it.
- Source: argosy-sigil 2.0.0 docs/platforms/dreamcast.md

## Summary of Changes

All 27 emulators are supported, with their nightly versions, in PRs 75 to 80, the PokeDaisy PR and the guide. docs/emulators.md says which of them were not tested on a device. The test on the Thor is part of the release.
