---
# savehalla-lf9e
title: A downloaded save isn't checked before it is restored
status: completed
type: bug
priority: normal
tags:
    - pr-1
created_at: 2026-12-25T19:30:09Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Refuse a download that isn't the save RomM listed.

PR 1: Answers, restores and writes under a running game. Found by: Core code review, Test coverage review (core:S1, tests:T5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S1

- S1. `sync/PullRunner.kt:228-240`: `Restored.contentHash` is never compared with RomM's hash. States are checked (line 266), but a wrong non-HTML body would be written as a raw `.srm` or `.sav` and recorded under RomM's hash. Compare the download before restoring. Confirmed gap, unlikely trigger.

### Test coverage review T5: A downloaded save is not verified before it is restored (bug + gap)

`core/sync/PullRunner.kt:120-124`, against `:266` for states
States are compared with RomM's hash of the file. Saves are only refused when the response is HTML. A 200 with JSON or plain text from a proxy goes to the restorer, and for raw formats (`.srm`, `.sav`) nothing in SaveHalla stops it. Whether sigil would refuse such a unit was not checked. A save's `contentHash` is the content hash the uploader sent, not an MD5 of the file, so a check has to recompute it the same way or compare another property such as size.
Add to `PullRunnerTest`: a wrong body with status 200 leaves the save alone.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

A save whose size differs from the one RomM listed is refused before anything is replaced. An integration test checks that RomM lists the uploaded size.
