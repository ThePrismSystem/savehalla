---
# savehalla-1ro5
title: Short reads and the helper's own file calls
status: completed
type: bug
priority: normal
tags:
    - pr-7
created_at: 2026-12-25T19:30:13Z
updated_at: 2026-12-25T22:31:23Z
parent: savehalla-gd6p
---

Notice a file that shrinks between chunks and test copy, hash, write and remove.

PR 7: Tests, scripts and CI. Found by: Test coverage review (tests:S5).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review S5

- **S5. Short reads.** `core/helper/HelperReads.kt` `readChunks` doesn't notice a file that shrinks between chunks, so a safety copy or state could be short without an error. `RootFileAccess.read` checks and is tested. `HelperRootAccess` copy, hash, write and remove have no unit test.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

readChunks asks for the file's size first and throws when the file ends short of it, so a safety copy, a state or a hash of a file cut short fails. HelperRootAccess's copy, hash, write and remove have unit tests against the fake helper, and count for coverage.
