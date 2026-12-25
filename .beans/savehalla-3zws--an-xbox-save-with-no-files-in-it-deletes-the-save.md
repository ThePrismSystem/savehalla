---
# savehalla-3zws
title: An Xbox save with no files in it deletes the save on the device
status: completed
type: bug
priority: low
tags:
    - pr-1
created_at: 2026-12-25T19:30:10Z
updated_at: 2026-12-25T20:03:32Z
parent: savehalla-4qfp
---

Refuse an empty unit.

PR 1: Answers, restores and writes under a running game. Found by: Test coverage review (tests:S9).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review S9

- **S9. Empty Xbox zip.** `app/xbox/XboxFolderRestorer.kt:43-66`: if a unit with no entries opens, `replace` writes nothing, removes every local file and answers Restored. A desktop JVM reads such a zip; Android's `ZipFile` may refuse it, which was not checked. Add an empty-unit test on both.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

An Xbox unit without files is refused.
