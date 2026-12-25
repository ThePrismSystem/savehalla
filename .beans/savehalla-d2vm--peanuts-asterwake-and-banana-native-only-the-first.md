---
# savehalla-d2vm
title: 'Peanuts, Asterwake and Banana Native: only the first user syncs'
status: completed
type: bug
priority: normal
tags:
    - pr-6
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:15:36Z
parent: savehalla-wlxc
---

Say so when an app has more users.

PR 6: Emulator save locations. Found by: Emulator save location review (emu:PN1, emu:Peanuts-low).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Emulator save location review PN1

- **PN1 MEDIUM** each app has several users; others' saves are `<id>_user_<uid>` (Users.java:114-120, UserSaveDirs.java). sigil leaves them out and SaveHalla doesn't say so. If the active user isn't the first, the first user's save is what syncs.

### Emulator save location review Peanuts-low

- LOW: a collection's games share the application's save id (Folders.saveId); not followed.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

When a save of another user exists, the Status screen says only the first user's saves are backed up. Sigil's layout has the first user only. A collection's games sharing one save ID aren't followed.
