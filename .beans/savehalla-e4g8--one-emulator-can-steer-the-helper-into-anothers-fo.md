---
# savehalla-e4g8
title: One emulator can steer the helper into another's folder
status: completed
type: bug
priority: high
tags:
    - pr-5
created_at: 2026-12-25T19:30:12Z
updated_at: 2026-12-25T21:54:52Z
parent: savehalla-7zrk
---

Limit each request to the emulator being synced.

PR 5: Root helper security. Found by: Comment and docs review, Root helper security review (helper:M1, comments:I8, comments:S8).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Root helper security review M1: M1 (medium) One emulator can steer the helper into another emulator's private folder

- Where: core/helper/PathPolicy.kt:33-39, 48, 51-63; app/work/SyncGraph.kt:164 (every definition's packages go in one Hello); core/sync/Redirects.kt:51-94; core/sync/EmulatorSync.kt:359-374
- Attacker: a compromised emulator, or an app installed under a supported package name, that the player has switched on for backup.
- Path: the allowlist is the union of all supported packages, not the emulator being synced. Two routes: (a) a settings file naming a folder in another emulator's /data/data or Android/data; (b) a symlink inside its own folder. `check` resolves the link first, then accepts any allowed folder, and `rootOf` pins the *target's* root, so O_NOFOLLOW never sees the link. docs/how-it-works.md says such a link is refused; that holds only when it leads outside every supported package.
- Impact: root reads the other emulator's files into the attacker's save (uploaded to the player's own server), and a pull or restore writes there. File names and formats are limited by the save layout; DuckStation's per-game card path accepts any absolute file name.
- Confidence: the crossing is confirmed in code. A full chain to code execution in the other emulator is plausible, not shown.
- Fix: scope each request or session to the one package being synced, and refuse a path whose resolved root differs from the root it was written under. Allow a cross-package folder only if the player confirms it.

### Comment and docs review I8: The helper does follow some symlinks

- Claim: `docs/how-it-works.md:115-117` ("never follows a symlink there ... refuses a path that passes through a symlink below the emulator's folder").
- Code: `core/helper/PathPolicy.kt:51-63` resolves the path with `canonicalFile` first, and the helper opens the resolved path (`core/helper/HelperRequestHandler.kt:161-168`, `HelperFileWriter.kt:34-38`). A link already in place that points inside any allowed folder, including another supported emulator's, is followed. Refused are links that lead outside, and links swapped in after the check. Lines 120-121 of the same list ("resolves symlinks ... before checking") contradict the claim.
- Correction: "A symlink that leads outside the allowed folders is refused, and so is one swapped in after the check."

### Comment and docs review S8

- S8. `docs/how-it-works.md:118-120`: the app names the packages of every supported emulator, not only those turned on (`SyncGraph.kt:164`). Say so, since it is the helper's real reach.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A session names one emulator package at most: the sync, restore or launch check's own. PathPolicy also refuses a link from one allowed package's folder into another's. how-it-works says so. A folder of another emulator named in a settings file is refused, with no way for the player to allow it.
