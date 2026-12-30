---
# savehalla-gvq6
title: Setup shows 0 games with saves before SaveHalla has looked
status: completed
type: bug
priority: low
created_at: 2026-12-30T17:41:50Z
updated_at: 2026-12-30T17:41:50Z
parent: savehalla-oj4d
---

The step Pick emulators shows '0 games with saves' for each emulator, because the first scan has not started.

## Tasks

- [x] Leave out the count until SaveHalla has looked at that emulator

## Summary of changes

The row shows only the version until SaveHalla has found the emulator's save folder.
