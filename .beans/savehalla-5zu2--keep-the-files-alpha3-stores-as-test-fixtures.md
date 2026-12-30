---
# savehalla-5zu2
title: Keep the files alpha.3 stores as test fixtures
status: completed
type: task
priority: normal
tags:
    - pr-7
created_at: 2026-12-26T07:41:08Z
updated_at: 2026-12-30T10:03:28Z
parent: savehalla-c0fr
---

StoredFilesTest loads the files each release left on players' devices. alpha.3 changed library.json (savedIn, contentSize) and RomM's cached catalog (sizes, saved). Add src/test/resources/stored/alpha.3 with files that release wrote.

## Summary of Changes

The code of alpha.3 wrote the files in stored/alpha.3. StoredFilesTest reads them, with the cached catalog.
