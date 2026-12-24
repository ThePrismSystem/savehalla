---
# savehalla-14f1
title: A failed read of an emulator's settings falls back to the default save folder
status: completed
type: bug
priority: high
tags:
    - pr-1
created_at: 2026-12-24T14:29:02Z
updated_at: 2026-12-24T15:25:20Z
parent: savehalla-xcni
---

An empty or failed read of the emulator's settings switches to the default folder or no moved folders, which in two-way sync can make an older save RomM's newest.

PR 1: Stop silent data problems. Found by: Silent failure review (silent-failures I6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I6: Reading the emulator's config can't tell "missing" from "failed", and an empty or failed read falls back to defaults

- `app/helper/HelperRootAccess.kt:34` (`as? Text` turns every Failure into null), `core/sync/LocalRootAccess.kt:18-20`. Callers: `core/sync/EmulatorSync.kt:283-295` (saveRootFrom → the first default root), `core/sync/Redirects.kt:43-54` (no redirects), `core/sync/EmulatorFolders.kt:125-137` (folders=[] → rescan without them), `core/sync/EmulatorSync.kt:199-203` (options, profileFrom → C2), `core/retroarch/RetroArchPlanner.kt:45` (empty cfg, so "syncs itself" isn't detected), `core/sync/EmulatorSync.kt:371` (melonDS). All of these are read before `QuietWaiter`, while the emulator may still be rewriting its config as it exits. Android's SharedPreferences moves the file to `.bak`, then rewrites it.
- Scenario (two-way): the read comes back empty, so the run uses the default root or no redirects. The default folder lacks the saves, so the result is DOWNLOAD. RomM's save is restored into the wrong folder, and the record is set to RomM's token. On the next run (config read fine) the real folder shows as a "local change" while `synced == remote`, so the result is UPLOAD with `overwrite=false`. The older real save becomes RomM's newest, and other devices pull it. A failed `gameFolders` read drops those games from the library until the next run, so the session just played isn't backed up.
- Fix: throw on a helper Failure other than NOT_FOUND. Read the config files after the quiet wait. If a source that named a root or redirect last run (`records.saveRoots`) now gives none, record an error and retry instead of switching roots. Don't overwrite `emulatorFolders` with an empty list from a failed or empty read.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A settings read that fails now throws (see savehalla-9e3w), so the run stops before choosing a root, reading redirects or noting game folders: last run's root and emulatorFolders stay as they were and the worker records the error. Test: EmulatorSyncTest.failedSettingsReadKeepsTheLastRoot (guard on the core side; the red is the access tests). An empty or missing settings file still means the defaults; reading config after the quiet wait is left for later.
