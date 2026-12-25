---
# savehalla-1u1u
title: Restores drop RomM's file name
status: completed
type: bug
priority: high
tags:
    - pr-2
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T21:06:55Z
parent: savehalla-u6vv
---

Pass the unit's file name to sigil so cart, VMU and controller pak saves go back where they came from.

PR 2: Use all of what sigil reports. Found by: Core code review (core:I7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review I7: Restores drop the stored file name, so some saves go to the wrong place

Confirmed from sigil's documentation and the code; not reproduced.

- `sync/SaveRestorer.kt:15-18` (`RestoreRequest`) and `sync/PullRunner.kt:222` don't carry `RommSave.fileName`, and `app/sigil/SigilSaveRestorer.kt:24` calls the overload whose `unitName` is null. Sigil's `docs/sync.md` says the name must go back as RomM reports it.
- Without it, a Sega CD or Saturn save that lives only on the RAM cart (`cart.ram`) goes to internal memory, a Dreamcast save only on `vmu_B1.bin` goes to A1, and a lone N64 `pak2` goes to pak 1. RetroArch's definition covers all four systems. A cart save too big for internal memory fails with NO_SPACE.
- Fix: pass `fileName` through `RestoreRequest` to the overload with `unitName`.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

RestoreRequest carries RomM's file name, and the sigil restorer passes it on, so a cartridge or second memory unit save goes back where it was.
