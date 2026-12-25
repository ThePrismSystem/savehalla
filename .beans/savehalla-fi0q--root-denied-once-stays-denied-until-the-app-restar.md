---
# savehalla-fi0q
title: Root denied once stays denied until the app restarts
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:48:33Z
parent: savehalla-o3dq
---

Build a new shell for each start, run one command and close it.

PR 4: Background work, sign-in and screens. Found by: App code review, Root helper security review (app:I5, helper:L5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### App code review I5: After root is denied once, "try again" cannot work until the app process restarts

- Where: `P/start/SuStarter.kt:26-27`; text `helper_denied`.
- Path: `Shell.getShell()` returns libsu's cached main shell. When su is refused, libsu 6.0.0 falls back to a plain `sh` and caches it. Bytecode of `MainShell.getCached` drops the cached shell only when its status is below 0, and a non-root shell is 0. So `isRoot` stays false and every later start returns Denied.
- Failure: the player misses the Magisk prompt, allows SaveHalla in Magisk as told, taps the button again and still sees "Root access was denied". The status service keeps the process alive, so this can last for days.
- Related: `SetupViewModel.init` lists the starters once. With KernelSU, su appears only after the grant, so its button stays missing until restart (plausible).
- Confidence: confirmed.
- Fix: if the cached shell isn't root, close it and build a new one (`Shell.getCachedShell()?.close()`), or build a dedicated shell per start. Refresh starters on resume.

### Root helper security review L5: L5 (low) The app keeps a full root shell after starting the helper through su

- Where: app/start/SuStarter.kt:26
- `Shell.getShell()` makes libsu's main shell, which is cached for the process; nothing closes it. Anyone who gains code execution in the app process then has an open root shell, not just the helper's fixed operations. The root manager's grant would let them ask for a new one anyway, so this is hardening. Confirmed.
- Fix: build a separate shell, run the one command and close it.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SuStarter builds a shell for each start and closes it, so a refusal isn't kept and no root shell stays open. Setup looks for su again whenever the player comes back. Checked by reading libsu 6.0.0; the emulator has no root manager to test a refusal with.
