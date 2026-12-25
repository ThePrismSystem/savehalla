---
# savehalla-3e5f
title: 'RetroArch: N64 saves are looked for under the wrong core name'
status: completed
type: bug
priority: high
tags:
    - pr-6
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Both Android builds of Mupen64Plus-Next save under Mupen64Plus-Next.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:RA1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review RA1

- **RA1 HIGH** Mupen64Plus-Next is published for Android only as `mupen64plus_next_gles3` and `_gles2`. Their .info says `corename = "mupen64plus_next_gles3"`, but the core reports `library_name = "Mupen64Plus-Next"` (mupen64plus-libretro-nx libretro.c:656) and RetroArch sorts by that (runloop.c:8287-8293). RetroArchPlanner.kt and RetroArchHistory.libraryName use the .info name. Saves and states in `saves/Mupen64Plus-Next` are missed with default settings and pulls land in `saves/mupen64plus_next_gles3`; that core's override files are missed too. Fix: map both core files to `Mupen64Plus-Next`.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

RetroArchHistory.libraryName maps both Android builds of Mupen64Plus-Next to the name the core gives itself, so its saves, states, override files and options are found.
