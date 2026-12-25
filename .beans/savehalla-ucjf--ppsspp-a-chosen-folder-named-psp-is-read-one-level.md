---
# savehalla-ucjf
title: 'PPSSPP: a chosen folder named PSP is read one level too deep'
status: completed
type: bug
priority: high
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Use the parent as the save root, as PPSSPP does.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:P1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review P1

- **P1 HIGH** when the chosen folder is itself named `PSP` (any case), PPSSPP uses it as the PSP folder: saves are in `<folder>/SAVEDATA` (PathUtil.cpp:98-104; the same code is in v1.17.1, v1.18.1, v1.19.3 and Duo). SaveHalla (ppsspp.json, ppsspp-duo.json; SaveRootSource.kt:63-71) always adds `PSP/`. Trigger: pick /storage/emulated/0/PSP. Nothing is backed up, no message, and a pull goes to `PSP/PSP/SAVEDATA`, which PPSSPP never reads. Fix: when the folder's name is PSP, use its parent as the save root.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A picked folder itself named PSP, in any case, makes its parent the save root.
