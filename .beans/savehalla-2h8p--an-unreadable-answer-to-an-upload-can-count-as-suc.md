---
# savehalla-2h8p
title: An unreadable answer to an upload can count as success
status: completed
type: bug
priority: high
tags:
    - pr-3
created_at: 2026-12-25T19:30:11Z
updated_at: 2026-12-25T21:32:12Z
parent: savehalla-jyrz
---

Accept only a save that wasn't in the slot before.

PR 3: Say what isn't backed up. Found by: Silent failure review (silent:I6).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Silent failure review I6: An upload with an unreadable answer is taken as done if any older save of this device exists

- `core/romm/RommClient.kt:96-104`
- On a 2xx answer that isn't a save, the client lists the slot and returns the newest save this device ever made there. Nothing checks that it is new. If something in front of RomM answered the POST with a 200 page and the upload never arrived, last week's save is returned. `BackupRunner` then stores the new snapshot, hash and sigil state (`core/backup/BackupRunner.kt:321-338`), and the save isn't sent again until it changes.
- Existing tests cover "found" and "nothing from this device"; I saw none for "only an older one".
- Confirmed for the logic; plausible for the trigger (a proxy that breaks the POST but not the GET).
- Fix: accept the listed save only if it is new, for example its ID wasn't in the slot before the upload. Otherwise keep the error.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

An upload whose answer can't be read counts as done only when the newest save this device made in the slot has the same contents as the upload.
