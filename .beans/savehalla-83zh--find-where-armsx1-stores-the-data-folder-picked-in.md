---
# savehalla-83zh
title: Find where ARMSX1 stores the data folder picked in setup
status: completed
type: task
priority: normal
tags:
    - pr-5
created_at: 2026-12-24T14:29:04Z
updated_at: 2026-12-24T21:57:22Z
parent: savehalla-2asv
---

ARMSX1 is closed source. Look at its private files on the Thor during the play test, after a data folder has been picked, to find the setting that names it.

PR 5: Emulator save folders. Found by the emulator save-folder check.

## Checklist

- [x] Confirm the setting in the emulator's source and cite it in the definition's sources

## Summary of Changes

ARMSX1's source is now public (ARMSX2/ARMSX1 on GitHub, app id com.nanodata.armsx). Its setup stores the picked data folder as the systemDir preference in shared_prefs/ARMSX2.xml, an absolute path, and removes it for internal storage; the data root falls back to getExternalFilesDir(null). Cited in armsx1.json's sources; no Thor look needed.
