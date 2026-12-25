---
# savehalla-z2so
title: A game that couldn't be identified is never tried again
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Store which version identified the library and try again after an update.

PR 3: Say what isn't backed up. Found by: Type design review (types:T9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Type design review T9: The library cache doesn't record which app version identified each game

- `C/library/LocalGame.kt:6-27`; `C/library/LibraryScanner.kt:55-61,113-116`
- `platform = null` or `identity = null` is stored and reused as long as size and mtime match. "Not identified by that version" and "can't be identified" are the same value. When an app update adds a platform for a shared extension such as `.iso`, or a better sigil, games already scanned as unknown stay unknown and are never synced. Nothing resets the cache on update.
- Fix: store an identifier version (sigil version plus a hash of the extension map) in LibraryIndex and re-identify on a mismatch, keeping hashes.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Each library entry keeps the sigil version and a hash of the platforms it was identified with. A sync after either changes reads the games again and keeps their hashes. Games without an ID are read again at every scan.
