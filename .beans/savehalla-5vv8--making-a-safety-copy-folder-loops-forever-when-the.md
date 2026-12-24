---
# savehalla-5vv8
title: Making a safety copy folder loops forever when the folder can't be made
status: completed
type: bug
priority: high
tags:
    - pr-4
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T20:28:24Z
parent: savehalla-9d3c
---

On a full disk the pull spins at full CPU.

PR 4: Background work, sign-in and stored state. Found by: Core code review (code-core 4).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review 4: `SafetyCopies.newFolder` loops forever when the folder can't be made

`core/sync/SafetyCopies.kt:68`

`while (!folder.mkdirs()) folder = File(dir, "$base-${++n}")` never ends if `mkdirs` keeps failing: disk full (common on handhelds full of ROMs), `safety` existing as a file, or a read-only filesystem. The loop doesn't suspend, so cancellation can't stop it. A pull, including a launch-popup pull, spins at full CPU, and the worker thread never returns. The callers' `catch (IOException)` was meant to turn this into a failed pull.
Fix: create directories with `Files.createDirectory`, retry only on `FileAlreadyExistsException`, and bound the retries. Throw `IOException` otherwise.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

SafetyCopies.newFolder uses Files.createDirectory, tries the next name only on FileAlreadyExistsException, up to 100, and throws IOException otherwise. Tests: SafetyCopiesTest.folderThatCantBeMadeThrows, sameGameTwiceInOneMomentGetsTwoFolders.
