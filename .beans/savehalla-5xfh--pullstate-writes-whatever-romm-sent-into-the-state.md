---
# savehalla-5xfh
title: pullState writes whatever RomM sent into the state slot
status: completed
type: bug
priority: normal
tags:
    - pr-3
created_at: 2026-12-24T14:29:03Z
updated_at: 2026-12-24T19:19:47Z
parent: savehalla-03b8
---

PR 3: Two-way sync and the launch check. Found by: Test coverage review (tests S2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Test coverage review S2: Test coverage review

`pullState` writes whatever RomM sent into the state slot (`android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/sync/PullRunner.kt:273`) without comparing it to `remote.contentHash`. A 200 response carrying a proxy's HTML page would overwrite the state, though a safety copy is kept. Add a test with a mismatched body.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

PullRunner.place compares the downloaded state with RomM's content_hash before the safety copy and write: RomM 5.5.2 hashes a state as the MD5 of its bytes (assets_handler.compute_content_hash), or its own archive hash for a zip, which isn't checked. A mismatch notes an error on the game and answers Failed. Tests: PullRunnerTest.htmlPageInsteadOfAStateIsNotWritten, zippedStateIsWrittenWithoutTheCheck; fake sources now list real MD5s (fakeStateHash).
