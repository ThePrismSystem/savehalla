---
# savehalla-48ug
title: A lost store file ignores its backup
status: completed
type: bug
priority: low
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Read the backup when the main file is missing, and test that old records still decode.

PR 3: Say what isn't backed up. Found by: Core code review, Silent failure review, Test coverage review, Type design review (silent:M8, core:S7, tests:S10, types:T16).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review M8

- **M8. A store whose main file is missing ignores its backup.** `core/store/JsonFileStore.kt:32` returns the default without trying `.bak` or calling `onReset`. A crash between the move and the write in `recovered()` leaves exactly that. Confirmed, tiny window. Fix: try the backup when the file is missing.

### Core code review S7

- S7. `store/JsonFileStore.kt:30-34,63-76`: if the main file is missing but `.bak` exists (a crash inside `recovered`), the default is used and `onReset` isn't called. Try the backup first. Confirmed, very small window.

### Test coverage review S10

- **S10. Only a `.bak` left.** `core/store/JsonFileStore.kt:34` returns the default when the main file is missing, without looking at the backup or reporting a reset. A crash inside `recovered()`, between its move and its rewrite, gets there. No test covers it.

### Type design review T16: Records have no schema version, and the backup can't rescue a schema mistake

`C/store/JsonFileStore.kt:36-43,63-76`: `.bak` is the same bytes as the main file, so a field added without a default, or one entry that won't decode, resets all sync history (the player is told). Today's added fields have defaults. Add a version number, a rule that new fields have defaults, and a test that decodes a stored records.json from each release.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A missing store file comes back from its backup, or reports a reset. StoredFilesTest reads the records, settings and library of alpha.1 and alpha.2, and JsonFileStore says new fields need defaults. No version number was added: every upgrade so far works from the shape of the data, so nothing would read it.
