---
# savehalla-mdf8
title: 'Eden: its own game folders are dropped'
status: completed
type: bug
priority: normal
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Strip the quotes round a folder link.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:E1).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review E1

- **E1 MEDIUM** game folders are stored quoted when they are `content://` URIs with `%` (config.cpp:1016-1023, config.h:231-232). GameFolderSource.kt:36-61 keeps the quotes, so toPath gives null and Eden's own game folders are never scanned. Fix: strip surrounding quotes.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Quotes round an INI value are dropped before the folder link is read.
