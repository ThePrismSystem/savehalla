---
# savehalla-5qot
title: 'Other emulators: smaller gaps'
status: completed
type: bug
priority: low
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

The low findings for the remaining emulators.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:A1, emu:R1, emu:RA6, emu:RetroArch-low, emu:ARMSX1-low, emu:aPS3e-low, emu:Cemu-low, emu:hakuX-low, emu:XenDroid-low, emu:PPSSPP-low).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review A1

- **A1 LOW** original Lime3DS builds use the key LIME3DS_DIRECTORY, so no root is found. Azahar migrates it on upgrade (CitraDirectoryUtils.kt). Fix: fall back to that key.

### Emulator save location review R1

- **R1 LOW** a per-game card is kept in prefs `config.game.<serial>` and only reaches `gamesettings/<serial>_<CRC>.ini` at the next launch, so it is stale in between. The old `<CRC>.ini` name (VMManager.cpp:1718-1729) isn't read. Multitap cards and Slot_Enable are ignored.

### Emulator save location review RA6

- **RA6 LOW** with a key missing from retroarch.cfg, defaults are taken beside the config; RetroArch uses /storage/emulated/0/RetroArch when shared storage is writable (platform_unix.c:1621-1737). RetroArch normally writes the full paths, so this needs a config never saved.

### Emulator save location review RetroArch-low

- LOW: `.state.auto` isn't matched; `auto_overrides_enable = false` isn't honoured; a playlist's `DETECT` core and default core aren't used.

### Emulator save location review ARMSX1-low

- LOW: an unwritable systemDir makes the app fall back to its default folder; SaveHalla keeps reading the chosen one. Same for ARMSX2 and ARMSX3.

### Emulator save location review aPS3e-low

- LOW: the build file also carries a commented id `aenu.aps3e.premium` that isn't listed. I didn't establish whether it is released.

### Emulator save location review Cemu-low

- LOW: a hand-edited `mlc_path` is ignored. The Android code isn't in cemu-project/Cemu main, and I didn't diff the fork against its upstream port.

### Emulator save location review hakuX-low

- LOW: 0.3.x kept saves in a raw disk image under `x1box/` (PreviousVersion.kt); those installs give no save root.

### Emulator save location review XenDroid-low

- LOW: with the advanced `mount_memory_unit` option, whatever a game writes to MU: lands in `<root>/mu` (xendroid_emu.cpp:954-968), which isn't read.

### Emulator save location review PPSSPP-low

- LOW: without memstick_dir.txt on Android 10 or older, PPSSPP uses shared storage (NativeApp.cpp:744-748), but `{android_data}/files` is tried first (ppsspp.json saveRoot) and usually exists.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Fixed: Lime3DS's folder key, ARMSX2's per-game settings from its preferences, RetroArch's default folders on shared storage, auto_overrides_enable, a playlist's default core, and PPSSPP on shared storage. Left as they are, each needing a setup we have no report of: ARMSX2's old <CRC>.ini names, multitap cards and switched-off slots; an unwritable data folder in ARMSX1, 2 and 3; a hand-edited mlc_path in Cemu; hakuX 0.3's raw disk image; XenDroid's mount_memory_unit; and the commented-out aPS3e premium ID. RetroArch's automatic states aren't backed up, as DuckStation's resume states aren't; the docs say so.
