---
# savehalla-h0r8
title: A path with .. gets past the check for root folders
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:54:53Z
parent: savehalla-7zrk
---

Normalise paths before routing and refuse SaveHalla's own folder.

PR 5: Root helper security. Found by: Root helper security review (helper:L3).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Root helper security review L3: L3 (low) `..` in an emulator's settings points SaveHalla at its own private files

- Where: core/sync/DocumentTree.kt:25; core/files/RootPaths.kt:5-6; core/sync/RoutedRootAccess.kt:16; app/files/FileAccessFor.kt:13
- Attacker: a compromised emulator the player backs up.
- Path: `/storage/emulated/0/../../../data/data/<SaveHalla>/...` does not match `needsRoot`, so the app opens it directly with its own rights and no path policy. This is not a root access. It also lets an emulator without storage permission point SaveHalla at shared storage.
- Impact: reads or writes save-shaped files among SaveHalla's stores and safety copies. The token is sealed with a Keystore key. Routing confirmed; useful impact plausible.
- Fix: normalise paths before routing, refuse `..`, and refuse SaveHalla's own folder.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

RootPaths judges a path by where its .. lead and sends paths through /proc, /dev and /sys to the helper too, whose policy refuses SaveHalla's own folders.
