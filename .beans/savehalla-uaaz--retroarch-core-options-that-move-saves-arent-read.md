---
# savehalla-uaaz
title: 'RetroArch: core options that move saves aren''t read'
status: completed
type: bug
priority: normal
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Read the core options that change where a core saves.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:RA4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review RA4

- **RA4 MEDIUM** core options are never read, and sigil's `alternates` are ignored. SwanStation or PCSX ReARMed per-game or shared cards, Beetle PSX shared cards, Genesis Plus GX per-game backup RAM, Beetle Saturn's mednafen saves and Kronos's Beetle saves are looked up under the default names: missed silently, and pulls go to a file the core doesn't use. Fix: read retroarch-core-options.cfg and config/<core>/*.opt.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The options that move saves are read from the one file RetroArch takes them from and sent to sigil. Per-game cards are found by ID, shared cards by the IDs on them, and shared backup RAM is collected for each game of its system. A Beetle Saturn save from an older build is read from its .bkr.
