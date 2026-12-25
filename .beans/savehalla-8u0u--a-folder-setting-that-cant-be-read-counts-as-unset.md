---
# savehalla-8u0u
title: A folder setting that can't be read counts as unset
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Tell unset, set and unusable apart, and stop on the last.

PR 3: Say what isn't backed up. Found by: Silent failure review (silent:I4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I4: A setting that names a folder but can't be understood falls back to the default folder

- `core/sync/EmulatorSync.kt:364-383`, `core/sync/Redirects.kt:58-67`, `core/definitions/SaveFolders.kt:93-102`, `core/definitions/SaveRootSource.kt:67-69`, `core/definitions/XmlText.kt:27-31`, `core/sync/DocumentTree.kt:30,63-68`, `app/helper/HelperRootAccess.kt:53`
- Bean 14f1 made a failed read throw. These still give null and so mean "not set": malformed XML, a link to another provider or with a broken escape, and a file over 1 MB. A preferences file absent because Android is rewriting it (the old copy is `.bak`) reads as missing. The run takes the default root, or no redirect, without comparing it with `records.saveRoots[pkg]`, which line 324 already reads. `saveRoots` is then overwritten with the default.
- Effect in backup only: the real saves aren't backed up, and stale ones in the default folder may be uploaded. In two-way: no saves there means RomM's are pulled into the wrong folder; older saves there look like a local change, and with RomM unchanged they go up as the newest.
- 14f1's summary says "An empty or missing settings file still means the defaults" and leaves reading after the quiet wait for later. No open bean covers it. CHANGELOG describes a broken escape as naming no folder, so part of this is a past decision; it is reported because the result is the case 14f1 set out to stop.
- Confirmed in code; how often a settings file is caught in that state is plausible only.
- Fix: return three outcomes: unset, a path, or set but unusable. Throw on the last. When the root differs from the last run's and no setting names the new one, stop and say so. Read `<file>.bak` when it exists.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Text that isn't XML, a link SaveHalla can't follow and a file over 1 MB throw instead of counting as unset. A shared preferences file is read from its .bak while Android rewrites it. When the setting that named the save root is gone, one run stops and the next uses the default folder.
