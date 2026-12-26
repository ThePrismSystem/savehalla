---
# savehalla-7egl
title: 'RetroArch: games opened through Android''s file picker aren''t matched'
status: completed
type: bug
priority: normal
tags:
    - pr-9
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-26T07:25:36Z
parent: savehalla-cpsr
---

Thor check 5 first. It needs the Play Store build.

PR 9: After the Thor checks. Found by: Emulator save location review (emu:RA3).

## Checklist

- [x] Check it on the Thor (it doesn't have the Play Store build)
- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review RA3

- **RA3 MEDIUM** history and playlist paths aren't converted from saf:// (RetroArchHistory.kt `cores`), while the library uses plain paths. Games opened through Android's picker, the only way in Play Store builds, which drop the storage permissions (playStoreNormal/AndroidManifest.xml), would show "Play it once in RetroArch" for ever. From the code; not observed on a device. Fix: DocumentTree.toPath on each path.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The Thor has the standard RetroArch build, not the Play Store one, so this was fixed from the source and not seen on a device. A saf:// path in the history or a playlist is turned into the plain path the library uses.
