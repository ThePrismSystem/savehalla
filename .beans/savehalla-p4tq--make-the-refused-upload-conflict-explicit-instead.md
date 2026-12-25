---
# savehalla-p4tq
title: Make the refused-upload conflict explicit instead of remoteId == null
status: completed
type: task
priority: low
tags:
    - pr-7
created_at: 2026-12-24T14:29:07Z
updated_at: 2026-12-25T01:47:58Z
parent: savehalla-bgm3
---

PR 7: Docs, comments and cleanup. Found by: Type design review (types S5).

## Checklist

- [x] Do it, with tests where it changes behavior

## Review findings

### Type design review S5: The refused-upload conflict is marked by `remoteId == null`

- **Where:** `TwoWaySync.kt:139`, with `Conflict`'s three nullable remote fields at `Conflicts.kt:11-27`
- **Change:** Nest `remote: RemoteSave?` and make the refused-upload case explicit.

Paths in the findings: `P/` and `app/` mean `android/app/src/main/kotlin/io/github/theprismsystem/savehalla/`; `core/` means `android/core/src/main/kotlin/io/github/theprismsystem/savehalla/core/`.

## Summary of Changes

Conflict.rommSideKnown names the case (test rommsSideIsKnownOnceAListShowsIt); TwoWaySync's refused-upload check uses it. The stored fields stay flat, so records.json needs no migration.
