---
# savehalla-f536
title: 'DolphinCS: internal storage and SD card modes aren''t read'
status: completed
type: bug
priority: high
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Map both modes to their dolphin-emu folders.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:D0).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review D0

- **D0 HIGH** DolphinCS modes 1 and 2 aren't mapped. Trigger: choose SD card in DolphinCS. SaveHalla keeps using Android/data: nothing or stale saves are backed up and pulls land where the app doesn't read. Fix: map mode 1 to /storage/emulated/0/dolphin-emu and 2 to /storage/<volume>/dolphin-emu.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

userDirectoryMode 1 and 2 use dolphin-emu on shared storage and on the SD card. With the card out, the run stops and says so.
