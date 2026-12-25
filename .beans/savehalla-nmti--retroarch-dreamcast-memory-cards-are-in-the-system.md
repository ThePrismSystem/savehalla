---
# savehalla-nmti
title: 'RetroArch: Dreamcast memory cards are in the system folder'
status: completed
type: bug
priority: high
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Read system_directory and Flycast's VMU option.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:RA2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review RA2

- **RA2 HIGH** Flycast by default (`reicast_per_content_vmus = disabled`) keeps VMUs in `<system folder>/dc/vmu_save_A1.bin` (flycast oslib.cpp getVmuPath, libretro.cpp:2255, libretro_core_options.h:1193-1205). sigil's dreamcast.md tells the client to pass that folder. RetroArchConfig.kt never reads `system_directory` and RetroArchPlanner.kt passes the save folder. All Dreamcast saves at default settings are missed and pulls go where Flycast never looks. Fix: read system_directory and the core option, and use `<system>/dc` unless VMUs are per game.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Flycast's cards are read from dc in the system folder, unless its option gives each game its own. system_directory and systemfiles_in_content_dir are read.
