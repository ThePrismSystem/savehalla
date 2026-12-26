---
# savehalla-lic1
title: Two readers of cue sheets disagree
status: completed
type: bug
priority: low
tags:
    - pr-8
created_at: 2026-12-25T19:30:14Z
updated_at: 2026-12-25T22:49:22Z
parent: savehalla-v9ew
---

Share one parser.

PR 8: Docs, types and simplification. Found by: Simplification review (simplify:P2).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Simplification review P2

- **Two cue readers disagree (low).** C/library/LibraryScanner.kt:138-147 ignores unquoted file names and gdi tracks, which C/upload/DiscFiles.kt:8-41 reads. Sharing DiscFiles' parser changes which tracks the scanner hides, so it needs a test.

Paths in the findings: `P/`, `A/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `C/` and `core/` mean `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

The scanner and game uploads read cue and gdi sheets with DiscFiles.tracks, so tracks named without quotes, and those of a gdi, aren't listed as games.
