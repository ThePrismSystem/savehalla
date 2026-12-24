---
# savehalla-0lnw
title: Folders picked from the Documents root map to the wrong path
status: completed
type: bug
priority: normal
tags:
    - pr-5
created_at: 2026-12-24T14:29:05Z
updated_at: 2026-12-24T21:55:18Z
parent: savehalla-2asv
---

PR 5: Emulator save folders. Found by: Core code review (code-core S7).

## Checklist

- [x] Write a test that fails because of this
- [x] Fix it and see the test pass
- [x] Add a line to CHANGELOG.md under Unreleased if a player would notice

## Review findings

### Core code review S7: Core code review

`core/sync/DocumentTree.kt:25`: ExternalStorageProvider's `home:` tree IDs (the Documents root) map to `/storage/home/...`. They should map to `$shared/Documents/...`.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

DocumentTree.toPath maps ExternalStorageProvider's home root (ROOT_ID_HOME) to $shared/Documents, which also covers RetroArch's saf:// links. Test: DocumentTreeTest.homeTreeIsDocuments.
