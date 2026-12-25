---
# savehalla-a4ap
title: README and emulator guide lines that are out of date
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:06Z
updated_at: 2026-12-25T01:13:09Z
parent: savehalla-o9ym
---

PR 7: Docs, comments and cleanup. Found by: Comments and docs review (comments S3, comments S11, comments S12).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Comments and docs review S3: Comments and docs review

`android/core/src/main/resources/emulators/pcsx2.json:58` and `docs/emulators.md:120`: "…which Phase 1 doesn't read". All phases are built and none reads `gamesettings/<CRC>.ini`. Suggest "which SaveHalla doesn't read".

### Comments and docs review S11: Comments and docs review

`README.md:19-20`: "What it needs" names only su and the Thor's root service. The code also starts the helper through a firmware's "Run script as Root" menu (`ScriptStarter`), as how-it-works:127-130 and PRODUCT.md:56-58 say. Add it.

### Comments and docs review S12: Comments and docs review

`README.md:47-48`: "Other emulators you have installed are listed on the Emulators screen as not supported yet." `InstalledEmulators.rows` lists only installed packages that appear in `catalog.json` (muninn's catalog). Suggest "Other emulators from SaveHalla's catalog…".

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Fixed in Task 7.2 (PR 7). Already right by then: restore and launch check for RetroArch and WatermelonDS (PR 3), pcsx2 gamesettings (PR 5), the logo line (PR 10). Redact is left to savehalla-xxxz.
